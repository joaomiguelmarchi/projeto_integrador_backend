# Manual de integração do prontuário — frontend ↔ backend

Este arquivo pode ser enviado inteiro ao chat do projeto frontend. O contrato foi conferido em 12/11/2026 no código deste backend e nos testes automatizados (`src/test/kotlin/org/pi/PatientRecordFlowTest.kt`). Ele implementa o guia `doc/integracao-prontuario-backend.md` do frontend, com as diferenças apontadas na seção 11. Os IDs e nomes dos exemplos são ilustrativos.

## 1. Instrução para o chat do frontend

Integre a tela `/prontuarioPaciente` (`src/presentation/views/PatientRecordView.vue`) com a API descrita neste manual.

**Antes de alterar:**
- Inspecione a view, `src/infrastructure/http/api.ts` e os serviços existentes (`AppointmentService.ts`, `PatientService.ts`).
- Reutilize o cliente `api`, o padrão `unwrap` do envelope e o `getApiErrorMessage`.
- Preserve o layout atual.

**O que fazer:**
- Crie `src/infrastructure/services/AnamnesisService.ts` e `src/infrastructure/services/ExamService.ts`.
- Estenda `AppointmentService.ts` e `PatientService.ts` conforme a seção 9.
- Substitua os dados guardados só em memória: anamnese, exames com `URL.createObjectURL` de arquivos locais e o histórico fixo no código.
- Adicione o campo **Cidade**, obrigatório, ao cadastro de paciente.
- Trate os estados de carregamento, lista vazia, erro, sessão expirada e paciente inativo.

**Restrições:**
- Não invente rotas nem campos.
- Não calcule nada no backend que já é calculado no frontend (alertas de saúde).

Ao terminar, rode o lint, o type-check e o build do frontend e informe as limitações que restarem.

## 2. URL, autenticação e cliente HTTP

- A API de desenvolvimento roda em `http://localhost:9090` (`VITE_API_URL`), sem prefixo `/api`. O Swagger fica em `http://localhost:9090/q/swagger-ui`.
- Todas as rotas deste manual exigem sessão. A autenticação usa um cookie `HttpOnly`, então mantenha `withCredentials: true` (o `api.ts` já faz isso).
- O CORS libera `http://localhost:5173` e `http://127.0.0.1:5173` com credenciais e expõe o cabeçalho `Content-Disposition`.
- Sem sessão, a API responde **401** e o interceptor do `api.ts` já encerra a sessão. Sem permissão, responde **403**.

O cliente `api` tem três pontos que afetam esta tela:

| Configuração atual em `api.ts` | Impacto | Como tratar |
| --- | --- | --- |
| `headers: { 'Content-Type': 'application/json' }` | O axios converte `FormData` em JSON se esse cabeçalho for mantido no upload. | No upload, passe `headers: { 'Content-Type': 'multipart/form-data' }`. O axios completa o `boundary` sozinho. **Não** monte o `boundary` à mão. |
| `timeout: 15000` | Um envio de até 10 arquivos de 10 MB pode passar de 15 s. | No upload e no download, passe um `timeout` maior, como `120000`. |
| `getApiErrorMessage` lê `error.response.data.error.message` | Com `responseType: 'blob'`, o corpo de erro chega como `Blob`, e a mensagem se perde. | No download, converta o Blob de erro em JSON antes de exibir. A seção 9.2 mostra como. |

## 3. Envelope e erros

Toda resposta JSON segue o envelope já usado pelos outros módulos:

```json
{ "data": { "...": "..." }, "error": null }
{ "data": null, "error": { "code": "PATIENT_NOT_FOUND", "message": "Paciente não encontrado." } }
```

- Em caso de sucesso, `data` nunca vem `null`. Listas vazias vêm como `[]`, e o DELETE devolve `true`.
- **Exceção:** `GET /exam/{id}/file` devolve o arquivo binário, sem envelope.
- O campo `error.message` vem em português e pode ser exibido direto ao usuário.

| HTTP | `error.code` | Quando acontece | O que o frontend deve fazer |
| --- | --- | --- | --- |
| 400 | `VALIDATION_ERROR` | Corpo inválido: pergunta desconhecida, resposta fora das opções, cidade vazia, data futura, tipo de exame inválido, nenhum arquivo, mais de 10 arquivos. | Exibir a mensagem e manter o formulário com os dados. |
| 400 | `EXAM_INVALID_FILE` | Algum arquivo não é imagem nem PDF, ou está vazio. **Nada é salvo.** | Exibir a mensagem, que traz o nome do arquivo, e deixar o usuário refazer a seleção. |
| 413 | `EXAM_FILE_TOO_LARGE` | Algum arquivo passa de 10 MB. **Nada é salvo.** | Igual ao caso anterior. |
| 413 | sem envelope | A requisição inteira passa de 105 MB e é cortada pelo servidor. | Mensagem genérica. A validação no cliente (seção 6.2) evita esse caso. |
| 404 | `PATIENT_NOT_FOUND` | O `patientId` não existe. | Avisar, limpar a seleção e recarregar a lista de pacientes. |
| 404 | `EXAM_NOT_FOUND` | Exame inexistente ou já removido. | Remover o item da tela e recarregar a lista de exames. |
| 409 | `PATIENT_INACTIVE` | Tentativa de salvar anamnese, anexar exame ou remover exame de um paciente inativo. | Exibir a mensagem. Para paciente inativo, a tela deve ficar somente leitura. |
| 409 | `CONFLICT` | Outra operação alterou o mesmo registro ao mesmo tempo. | Exibir a mensagem e recarregar a anamnese. |
| 401/403 | `UNAUTHORIZED`/`FORBIDDEN` | Sessão ausente ou expirada, ou acesso negado. | O interceptor já trata. |

## 4. Mapa de endpoints

| Ação na tela | Método e rota | `data` na resposta |
| --- | --- | --- |
| Abrir a tela ou o diálogo "Selecionar paciente" | `GET /patient/list` (já existia) | `ApiPatient[]`, agora com `city` |
| Selecionar paciente: anamnese | `GET /anamnesis/details/{patientId}` | `ApiAnamnesis` (vem vazia se o paciente ainda não tem) |
| Selecionar paciente: exames | `GET /exam/list?patientId={id}` | `ApiExam[]` |
| Selecionar paciente: histórico | `GET /appointment/list?patientId={id}` | `ApiAppointment[]`, agora com `professionalName` |
| Botão "Salvar" (aba Anamnese) | `POST /anamnesis/save` | `ApiAnamnesis` salva |
| Botão "Anexar" (aba Exames) | `POST /exam/upload` (multipart) | `ApiExam[]` criados |
| Miniatura ou botão olho | `GET /exam/{id}/file` | binário (sem envelope) |
| Botão lixeira | `DELETE /exam/delete/{id}` | `true` |
| Cadastro e edição de paciente | `POST /patient/register` / `POST /patient/edit` | `ApiPatient`, com `city` obrigatório |

Ao selecionar um paciente, dispare as três chamadas em paralelo com `Promise.allSettled` e um `AbortController`. Se o usuário trocar de paciente antes das respostas chegarem, aborte as requisições anteriores e descarte respostas atrasadas. Cada aba mostra o próprio erro: uma falha nos exames não deve esconder a anamnese.

## 5. Anamnese

### 5.1 `GET /anamnesis/details/{patientId}`

A resposta sempre traz **todas** as perguntas dos dois modelos: 33 do adulto e 11 do pediátrico. Perguntas não respondidas vêm com `answer: null, details: ""`. Os textos nunca vêm `null`, vêm `""`.

Exemplo de paciente **sem** anamnese salva (status 200, nunca 404):

```json
{
  "data": {
    "id": null,
    "patientId": 7,
    "selectedType": "ADULTO",
    "updatedAt": null,
    "updatedByName": null,
    "adult": {
      "mainComplaint": "", "brushingFrequency": "", "flossUse": "",
      "responses": {
        "currentHealthProblem": { "answer": null, "details": "" },
        "...": "demais 32 chaves",
        "pregnant": { "answer": null, "details": "" }
      }
    },
    "pediatric": {
      "mainComplaint": "", "siblingsCount": "", "mainCaregiver": "", "preferredActivity": "",
      "attends": { "school": false, "daycare": false, "afterSchool": false },
      "schoolPeriod": "", "brushing": "", "brushingFrequency": "", "flossUse": "",
      "schoolServices": { "medicalCare": false, "dentalCare": false, "food": false },
      "firstDentistVisit": null,
      "lastDentistVisit": "",
      "responses": { "prenatalCare": { "answer": null, "details": "" }, "...": "demais 10 chaves" }
    }
  },
  "error": null
}
```

Depois do primeiro salvamento, `id`, `updatedAt` (`YYYY-MM-DDTHH:mm:ss`, horário da clínica) e `updatedByName` (nome do usuário que salvou) vêm preenchidos. Use esses campos para mostrar "Última atualização em 12/11/2026 10:42 por Dra. Ana Paula". Se `id` for `null`, mostre "Anamnese ainda não preenchida".

### 5.2 `POST /anamnesis/save`

O corpo tem o mesmo formato da resposta. `patientId` é obrigatório. `id`, `updatedAt` e `updatedByName` são ignorados.

> **Atenção: o save substitui a anamnese inteira.** Qualquer pergunta ausente no corpo é gravada como `answer: null`, e um bloco `adult` ou `pediatric` ausente é gravado como vazio. Por isso, **envie sempre o estado completo dos dois modelos**, inclusive do que não está selecionado. Se só o modelo visível for enviado, o que foi preenchido no outro se perde.

```json
{
  "patientId": 7,
  "selectedType": "ADULTO",
  "adult": {
    "mainComplaint": "Dor no dente 36 ao mastigar",
    "brushingFrequency": "3 vezes",
    "flossUse": "Às vezes",
    "responses": {
      "currentMedication": { "answer": "SIM", "details": "Losartana 50mg" },
      "hypertension": { "answer": "SIM", "details": "" },
      "pregnant": { "answer": null, "details": "" }
    }
  },
  "pediatric": { "...": "estado atual completo do formulário pediátrico" }
}
```

A resposta traz a anamnese salva, já com `id` e `updatedAt`. **Substitua o estado do formulário por ela**, porque o servidor normaliza os dados (veja abaixo).

**Regras de validação e normalização:**

| Campo | Regra |
| --- | --- |
| `selectedType` | `ADULTO` ou `PEDIATRICO`. Se vier `null` ou vazio, vale `ADULTO`. Outro valor → 400. |
| Chaves de `responses` | Precisam existir no catálogo do modelo (`src/main/kotlin/org/pi/model/PatientRecord.kt`, objeto `AnamnesisCatalog`, idêntico às tabelas 4.2 do guia). Chave desconhecida → 400 `Pergunta desconhecida no modelo adulto: 'x'.` |
| `answer` | Precisa estar entre as opções da pergunta, senão → 400 `Resposta inválida para a pergunta 'É diabético?'.`. `null` ou `""` significa não respondida. |
| `details` | Só é gravado nas perguntas que têm campo de detalhe. Nas outras, é descartado e volta como `""`. Máximo de 500 caracteres. |
| `firstDentistVisit` | `SIM`, `NAO` ou `null`. |
| Textos | O servidor aplica `trim`. Limites: `mainComplaint` até 1000, `siblingsCount` até 50, demais até 500. Acima disso → 400. |
| Booleanos | `attends.*` e `schoolServices.*`. Se vierem `null`, valem `false`. |
| Paciente inativo | 409 `PATIENT_INACTIVE`. |

Opções aceitas por pergunta:
- **SNX** = `SIM`, `NAO`, `NAO_SEI`
- **SN** = `SIM`, `NAO`
- `initialFeeding` = `PEITO`, `MAMADEIRA`
- `fruitsAndVegetables` = `SIM`, `NAO`, `POUCO`

A lista de qual pergunta usa qual conjunto está nas tabelas 4.2 do guia.

### 5.3 Mapeamento entre a API e a tela

| API | Tela |
| --- | --- |
| `SIM` / `NAO` / `NAO_SEI` / `POUCO` / `PEITO` / `MAMADEIRA` / `null` | `Sim` / `Não` / `Não sei` / `Pouco` / `Peito` / `Mamadeira` / `''` |
| `ADULTO` / `PEDIATRICO` | `adult` / `pediatric` |
| `firstDentistVisit`: `SIM` / `NAO` / `null` | `Sim` / `Não` / `''` |

O mapeamento deve funcionar nos dois sentidos: converta ao carregar e desconverta ao salvar. Mantenha os textos com acento só na camada de apresentação.

### 5.4 Alertas de saúde

Os alertas continuam calculados no frontend (`ClinicalHealthAlerts.ts`), a partir das respostas devolvidas pelo GET ou pelo save. São considerados os dois modelos, independentemente de `selectedType`. Recalcule os alertas depois de cada save bem-sucedido.

## 6. Exames

### 6.1 `GET /exam/list?patientId={id}`

Devolve os exames do mais recente (`createdAt`) para o mais antigo, sem os removidos.

```json
{
  "data": [
    {
      "id": 31,
      "patientId": 7,
      "type": "RADIOGRAFIA_PANORAMICA",
      "date": "2026-11-10",
      "notes": "Pré-tratamento ortodôntico",
      "fileName": "panoramica_maria.jpg",
      "fileType": "image/jpeg",
      "size": 482133,
      "createdAt": "2026-11-12T10:50:00"
    }
  ],
  "error": null
}
```

- `size` vem em bytes. Formate como KB ou MB na tela.
- `fileType` é o tipo MIME **detectado pelo servidor**, e é ele que define se o item mostra miniatura (`image/*`) ou ícone de PDF (`application/pdf`).
- A resposta não traz URL do arquivo. Monte o caminho a partir do `id` (seção 6.3).

| `type` | Texto na tela |
| --- | --- |
| `RADIOGRAFIA_PANORAMICA` | Radiografia panorâmica |
| `RADIOGRAFIA_PERIAPICAL` | Radiografia periapical |
| `TOMOGRAFIA` | Tomografia |
| `FOTOGRAFIA_INTRAORAL` | Fotografia intraoral |
| `EXAME_LABORATORIAL` | Exame laboratorial |
| `OUTRO` | Outro |

### 6.2 `POST /exam/upload` (`multipart/form-data`)

| Campo | Valor | Regra no servidor |
| --- | --- | --- |
| `patientId` | número em texto | Obrigatório. O paciente precisa existir e estar ativo. |
| `type` | um dos valores da tabela acima | Obrigatório, em maiúsculas exatamente como na tabela. |
| `date` | `YYYY-MM-DD` | Obrigatório. Não pode ser posterior a hoje no fuso `America/Sao_Paulo`. |
| `notes` | texto | Opcional. O servidor aplica `trim`. Até 500 caracteres. |
| `files` | arquivo, **repetindo o campo `files`** uma vez por arquivo | De 1 a 10 arquivos, até 10 MB cada. Aceita PDF, PNG, JPEG, GIF, WebP e BMP. |

- O tipo do arquivo é confirmado pelo **conteúdo**, não pela extensão. Um `.docx` renomeado para `.pdf` é recusado, e SVG não é aceito.
- **Tudo ou nada:** se um arquivo for inválido, nenhum é salvo.
- A resposta traz os exames criados, na ordem de envio. Junte-os à lista atual ou recarregue `GET /exam/list`.

**Validação no cliente antes de enviar.** Ela melhora a experiência do usuário, mas o servidor valida de novo. Use `accept="image/*,application/pdf"` no input e confira:
- quantidade entre 1 e 10;
- tamanho de cada arquivo `<= 10 * 1024 * 1024`;
- data não futura;
- tipo escolhido.

Não envie a requisição se alguma dessas checagens falhar.

### 6.3 `GET /exam/{id}/file`

- Devolve o binário com o `Content-Type` correto e `Content-Disposition: inline; filename="..."; filename*=UTF-8''...`.
- A rota exige o cookie de sessão. Por isso **não funciona** em `<img src>` nem em `<a href>` apontando direto para a API, que estão em outra origem. Baixe com o axios (`responseType: 'blob'`) e crie uma URL `blob:`.
- O nome do arquivo já vem em `fileName` na listagem. Não é preciso ler `Content-Disposition`.

**Miniaturas:**
- Baixe só as de imagens (`fileType` começando com `image/`), sob demanda, quando o card ficar visível.
- Guarde as URLs `blob:` num cache por `id`.
- Chame `URL.revokeObjectURL` ao trocar de paciente, ao remover um exame e no `onUnmounted`.

**Visualizar (botão olho):** baixe o blob, crie a URL e chame `window.open(url, '_blank', 'noopener')`. Revogue a URL depois de alguns segundos, ou mantenha-a no cache.

Se o exame foi removido ou não existe, a resposta é 404 com envelope JSON. Como a requisição pede blob, o JSON chega dentro de um `Blob` (veja `readBlobError` na seção 9.2).

### 6.4 `DELETE /exam/delete/{id}`

- A remoção é lógica e devolve `true`. O exame some da listagem, e o `GET /file` passa a dar 404.
- Remover de novo → 404 `EXAM_NOT_FOUND`. Paciente inativo → 409 `PATIENT_INACTIVE`.
- Peça confirmação dentro da própria tela antes de remover.
- Depois do sucesso, retire o item da lista e revogue a miniatura correspondente.

## 7. Histórico de atendimentos (aba "Dados pessoais")

Para trocar a lista fixa no código, use `GET /appointment/list?patientId={id}`.

- `start` e `end` são opcionais. Sem eles, a resposta traz todos os atendimentos do paciente, do mais recente para o mais antigo.
- Também vêm os atendimentos "avulsos" (sem paciente vinculado) cujo CPF é o do paciente.
- `patientId` inexistente → 404 `PATIENT_NOT_FOUND`. Valor não numérico → 400.
- Todos os status vêm na resposta, inclusive `CANCELADO`. Decida na tela se eles aparecem e com qual cor.

O formato é o mesmo `ApiAppointment` da agenda, com o novo campo `professionalName`:

```json
{
  "id": 33, "code": "#0000033", "status": "REALIZADO",
  "start": "2026-08-18T09:00:00", "end": "2026-08-18T10:00:00",
  "title": "Maria Oliveira", "patientId": 7, "patientName": "Maria Oliveira", "patientCpf": "55566677788",
  "professionalUserId": 3, "professionalName": "Dra. Ana Paula",
  "notes": "Profilaxia concluída sem intercorrências.",
  "procedures": [ { "id": 1, "procedureId": 4, "procedureCode": "#0000004", "description": "Limpeza Simples", "value": 150.00, "classification": "Prevenção" } ]
}
```

| Campo na tela | Origem |
| --- | --- |
| Data e hora | `start` |
| Status | `status` (`PENDENTE`, `CONFIRMADO`, `CANCELADO`, `REALIZADO`) |
| Procedimentos | `procedures[].description` |
| Profissional | `professionalName`. Pode vir `null` se o atendimento não tem profissional; mostre "—". |
| Observações | `notes` (pode vir `null`) |

O campo `professionalName` também passa a vir na agenda (`/appointment/list?start=&end=`). Ele é somente leitura e é ignorado em `register`/`edit`.

## 8. Cadastro de paciente: campo Cidade

- `city` passa a existir em `POST /patient/register`, `POST /patient/edit`, `GET /patient/list` e `GET /patient/details/{id}`.
- **Obrigatório** no cadastro e na edição. Vazio ou só espaços → 400 `A cidade é obrigatória.`. Acima de 100 caracteres → 400 `A cidade deve ter até 100 caracteres.`. O servidor aplica `trim`.
- Pacientes cadastrados antes desta versão vêm com `city: ""` na listagem. Ao editar um deles, o formulário precisa exigir a cidade antes de enviar.
- Preencha automaticamente com `localidade` do ViaCEP quando o CEP for consultado, mas deixe o campo editável.
- No prontuário, mostre o endereço como `Rua das Flores, 123 - Joinville`. Se `city` vier vazia, omita o trecho ` - cidade`.
- `state` (UF) e `zipCode` (CEP) **ainda não existem** no backend. Não os envie esperando persistência (seção 11).

## 9. Código de referência (TypeScript + axios)

Os exemplos seguem o padrão de `AppointmentService.ts`. Ajuste os nomes e caminhos ao projeto.

### 9.1 `AnamnesisService.ts`

```ts
import { api } from '../http/api';

export type ApiAnamnesisType = 'ADULTO' | 'PEDIATRICO';
export type ApiHealthAnswer = 'SIM' | 'NAO' | 'NAO_SEI' | 'POUCO' | 'PEITO' | 'MAMADEIRA';
export interface ApiQuestionResponse { answer: ApiHealthAnswer | null; details: string }
export type ApiResponses = Record<string, ApiQuestionResponse>;

export interface ApiAdultAnamnesis {
  mainComplaint: string;
  brushingFrequency: string;
  flossUse: string;
  responses: ApiResponses;
}
export interface ApiPediatricAnamnesis {
  mainComplaint: string;
  siblingsCount: string;
  mainCaregiver: string;
  preferredActivity: string;
  attends: { school: boolean; daycare: boolean; afterSchool: boolean };
  schoolPeriod: string;
  brushing: string;
  brushingFrequency: string;
  flossUse: string;
  schoolServices: { medicalCare: boolean; dentalCare: boolean; food: boolean };
  firstDentistVisit: 'SIM' | 'NAO' | null;
  lastDentistVisit: string;
  responses: ApiResponses;
}
export interface ApiAnamnesis {
  id: number | null;
  patientId: number;
  selectedType: ApiAnamnesisType;
  updatedAt: string | null;
  updatedByName: string | null;
  adult: ApiAdultAnamnesis;
  pediatric: ApiPediatricAnamnesis;
}
/** Corpo do save: estado COMPLETO dos dois modelos (o save substitui tudo). */
export type AnamnesisInput = Omit<ApiAnamnesis, 'id' | 'updatedAt' | 'updatedByName'>;

interface Envelope<T> { data: T; error?: { message?: string } | null }
function unwrap<T>(response: { data: Envelope<T> }): T {
  if (response.data?.error || response.data?.data == null) {
    throw new Error(response.data?.error?.message || 'Resposta inesperada da API.');
  }
  return response.data.data;
}

export const AnamnesisService = {
  async details(patientId: number, signal?: AbortSignal) {
    return unwrap(await api.get<Envelope<ApiAnamnesis>>(`/anamnesis/details/${patientId}`, { signal }));
  },
  async save(body: AnamnesisInput) {
    return unwrap(await api.post<Envelope<ApiAnamnesis>>('/anamnesis/save', body));
  },
};
```

### 9.2 `ExamService.ts`

```ts
import axios from 'axios';
import { api } from '../http/api';

export type ApiExamType =
  | 'RADIOGRAFIA_PANORAMICA' | 'RADIOGRAFIA_PERIAPICAL' | 'TOMOGRAFIA'
  | 'FOTOGRAFIA_INTRAORAL' | 'EXAME_LABORATORIAL' | 'OUTRO';
export interface ApiExam {
  id: number;
  patientId: number;
  type: ApiExamType;
  date: string;       // YYYY-MM-DD
  notes: string;
  fileName: string;
  fileType: string;   // MIME detectado pelo servidor
  size: number;       // bytes
  createdAt: string;  // YYYY-MM-DDTHH:mm:ss
}
export interface ExamUploadInput {
  patientId: number;
  type: ApiExamType;
  date: string;
  notes?: string;
  files: File[];
}

export const EXAM_MAX_FILES = 10;
export const EXAM_MAX_BYTES = 10 * 1024 * 1024;
const TRANSFER_TIMEOUT = 120_000;

interface Envelope<T> { data: T; error?: { message?: string } | null }
function unwrap<T>(response: { data: Envelope<T> }): T {
  if (response.data?.error || response.data?.data == null) {
    throw new Error(response.data?.error?.message || 'Resposta inesperada da API.');
  }
  return response.data.data;
}

/** Erros de rotas com responseType 'blob' chegam como Blob: extrai error.message do envelope. */
async function readBlobError(error: unknown): Promise<never> {
  if (axios.isAxiosError(error) && error.response?.data instanceof Blob) {
    try {
      const body = JSON.parse(await error.response.data.text());
      if (typeof body?.error?.message === 'string') throw new Error(body.error.message);
    } catch (parsed) {
      if (parsed instanceof Error && !(parsed instanceof SyntaxError)) throw parsed;
    }
  }
  throw error;
}

export const ExamService = {
  async list(patientId: number, signal?: AbortSignal) {
    return unwrap(await api.get<Envelope<ApiExam[]>>('/exam/list', { params: { patientId }, signal }));
  },
  async upload(input: ExamUploadInput) {
    const form = new FormData();
    form.append('patientId', String(input.patientId));
    form.append('type', input.type);
    form.append('date', input.date);
    if (input.notes) form.append('notes', input.notes);
    input.files.forEach(file => form.append('files', file, file.name));
    return unwrap(await api.post<Envelope<ApiExam[]>>('/exam/upload', form, {
      headers: { 'Content-Type': 'multipart/form-data' }, // sobrescreve o JSON padrão do api.ts
      timeout: TRANSFER_TIMEOUT,
    }));
  },
  /** Baixa o arquivo autenticado e devolve um Blob (crie/revogue a URL na view). */
  async file(id: number, signal?: AbortSignal): Promise<Blob> {
    try {
      const response = await api.get<Blob>(`/exam/${id}/file`, { responseType: 'blob', timeout: TRANSFER_TIMEOUT, signal });
      return response.data;
    } catch (error) {
      return readBlobError(error);
    }
  },
  async remove(id: number) {
    return unwrap(await api.delete<Envelope<boolean>>(`/exam/delete/${id}`));
  },
};

/** Validação no cliente antes do upload; devolve a mensagem de erro ou null. */
export function validateExamFiles(files: File[]): string | null {
  if (files.length === 0) return 'Selecione ao menos um arquivo.';
  if (files.length > EXAM_MAX_FILES) return `Envie no máximo ${EXAM_MAX_FILES} arquivos por vez.`;
  const big = files.find(f => f.size > EXAM_MAX_BYTES);
  if (big) return `O arquivo '${big.name}' excede o limite de 10 MB.`;
  const wrong = files.find(f => !(f.type.startsWith('image/') || f.type === 'application/pdf'));
  if (wrong) return `O arquivo '${wrong.name}' não é permitido. Envie apenas imagens ou PDF.`;
  return null;
}
```

Uso na view, com cache de miniaturas:

```ts
const thumbnails = new Map<number, string>();

async function thumbnail(exam: ApiExam) {
  if (!exam.fileType.startsWith('image/')) return null;
  if (!thumbnails.has(exam.id)) thumbnails.set(exam.id, URL.createObjectURL(await ExamService.file(exam.id)));
  return thumbnails.get(exam.id)!;
}
function releaseThumbnails() {
  thumbnails.forEach(url => URL.revokeObjectURL(url));
  thumbnails.clear();
}
async function openExam(exam: ApiExam) {
  const url = URL.createObjectURL(await ExamService.file(exam.id));
  window.open(url, '_blank', 'noopener');
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
// Chame releaseThumbnails() ao trocar de paciente e em onUnmounted.
```

### 9.3 Alterações em serviços existentes

```ts
// AppointmentService.ts
export interface ApiAppointment {
  // ...campos atuais
  professionalName: string | null; // novo, somente leitura
}
export const AppointmentService = {
  // ...métodos atuais
  async history(patientId: number, signal?: AbortSignal) {
    return unwrap(await api.get<Envelope<ApiAppointment[]>>('/appointment/list', { params: { patientId }, signal }));
  },
};
// Em AppointmentInput, exclua também 'professionalName' do Omit (o backend ignora o campo na escrita).

// PatientService.ts
export interface ApiPatient {
  // ...campos atuais
  city: string; // obrigatório em register/edit; "" em pacientes antigos
}
```

### 9.4 Carregar ao selecionar paciente

```ts
let controller: AbortController | null = null;

async function selectPatient(patientId: number) {
  controller?.abort();
  controller = new AbortController();
  const { signal } = controller;
  releaseThumbnails();
  const [anamnesis, exams, history] = await Promise.allSettled([
    AnamnesisService.details(patientId, signal),
    ExamService.list(patientId, signal),
    AppointmentService.history(patientId, signal),
  ]);
  if (signal.aborted) return; // usuário já trocou de paciente
  // Para cada resultado: 'fulfilled' → preenche a aba; 'rejected' → erro só daquela aba (getApiErrorMessage).
}
```

## 10. Checklist de verificação no frontend

**Anamnese**
- [ ] Paciente sem anamnese abre o formulário vazio no modelo Adulto, sem mensagem de erro.
- [ ] Ao salvar, depois recarregar a página e selecionar o mesmo paciente, os dados reaparecem nos dois modelos.
- [ ] Trocar de Adulto para Pediátrico e salvar não apaga o que foi preenchido no Adulto.
- [ ] "Última atualização" mostra a data e o nome devolvidos pelo save.
- [ ] Os alertas de saúde aparecem depois de salvar "Sim" em `diabetes` e continuam aparecendo depois de recarregar a página.

**Exames**
- [ ] Anexar 2 imagens de uma vez cria 2 cards com miniatura. Um PDF aparece com ícone e abre em nova aba.
- [ ] Um `.docx` (mesmo renomeado) é recusado com a mensagem do servidor, e nenhum exame é criado.
- [ ] Arquivo acima de 10 MB e data futura são barrados no cliente.
- [ ] A lixeira remove o card. Recarregar a página confirma que o exame não volta.

**Histórico e paciente**
- [ ] O histórico mostra os atendimentos reais do paciente, do mais recente ao mais antigo, com nome do profissional e procedimentos.
- [ ] Paciente inativo: salvar, anexar e remover mostram a mensagem de `PATIENT_INACTIVE` (ou ficam desabilitados).
- [ ] O cadastro de paciente exige Cidade, e editar um paciente antigo sem cidade obriga a preenchê-la.
- [ ] Trocar rapidamente de paciente não mistura dados de pacientes diferentes.

**Sessão**
- [ ] Sessão expirada em qualquer chamada leva ao login, sem loop de requisições.

## 11. Diferenças em relação ao guia e limites desta versão

- **Rotas do histórico:** foi escolhida a opção `GET /appointment/list?patientId=` (seção 6 do guia). A rota alternativa `/patient/{id}/appointments` não existe.
- **`code` do atendimento:** vem no formato `#0000033`, e não `AGD-000033` como no exemplo do guia (é o formato que a agenda já usava).
- **Formatos aceitos:** BMP foi incluído. SVG continua recusado.
- **Excluir exame de paciente inativo** também retorna 409 `PATIENT_INACTIVE`, pela regra de "alterar o prontuário".
- **Ainda não implementado:** `state` (UF), `zipCode` (CEP), `hasHealthAlerts` em `/patient/list`, miniatura no servidor (`/exam/{id}/thumbnail`) e histórico de versões da anamnese (só a última versão é guardada).
- **Permissões:** hoje qualquer usuário autenticado lê e altera prontuários. A restrição por perfil está pendente de definição (LGPD).
- As rotas antigas `/patient-record/*` foram **removidas**. Não as use.
