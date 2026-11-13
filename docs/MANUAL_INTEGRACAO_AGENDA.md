# Manual de integração da agenda — frontend ↔ backend

Este arquivo pode ser enviado inteiro ao chat do projeto frontend. Contrato conferido no código deste backend em 28/09/2026. Exemplos de IDs e cadastros são ilustrativos: substitua por registros reais. Não é necessário criar endpoints novos para o fluxo básico da agenda.

## 1. Instrução para o chat do frontend

Implemente a integração da tela de agenda existente com a API descrita neste manual. Primeiro inspecione a estrutura do frontend, seus componentes, calendário, autenticação e cliente HTTP. Reutilize os padrões existentes e preserve o layout. Substitua mocks e persistência local de atendimentos por chamadas reais. Implemente carregamento por período visível, detalhes, criação, edição, cancelamento, mudança de status e reagendamento, inclusive arrastar/redimensionar se o calendário já oferecer essas ações. Conecte os seletores aos pacientes e procedimentos cadastrados. Trate loading, lista vazia, erros e sessão expirada. Não invente rotas, filtros de servidor ou cadastro/listagem de profissionais. Use as regras e os exemplos abaixo como contrato; adapte o código à stack encontrada. Ao terminar, execute as verificações disponíveis no frontend e informe eventuais limitações que dependam do backend.

## 2. URL e autenticação

- API em desenvolvimento (`gradlew.bat quarkusDev` no Windows): `http://localhost:9090`.
- Fora do perfil dev, a porta configurada na aplicação é `9000`; use a URL externa do ambiente quando houver proxy ou contêiner.
- Não há prefixo `/api` configurado para estas rotas.
- Swagger da instância local: `http://localhost:9090/q/swagger-ui`.
- Para Vite, exemplo de `.env.local`: `VITE_API_URL=http://localhost:9090`. Se o projeto usar outra stack, adapte a configuração de ambiente.
- CORS permite atualmente `http://localhost:5173` e `http://127.0.0.1:5173`, com credenciais. Outra origem exige ajuste na configuração do backend ou proxy compatível.
- Use o mesmo hostname no frontend e backend: não misture `localhost` com `127.0.0.1`. O cookie é `HttpOnly`, `SameSite=Strict`, com nome definido pelo backend em `COOKIE_NAME`.
- Todas as rotas da agenda, pacientes, procedimentos e `/user/me` exigem autenticação.
- Envie `credentials: "include"` no Fetch ou `withCredentials: true` no Axios, inclusive no login. O navegador administra o cookie; não tente ler o cookie por JavaScript nem implementar autenticação apenas com Bearer/localStorage.

| Ação | Método e rota | Corpo / retorno em `data` |
| --- | --- | --- |
| Login | `POST /user/login` | Corpo `{ "email": "usuario@exemplo.com", "password": "senha" }`; retorna `{ "token": "...", "expiration": 3600 }` e define cookie. A duração é apenas ilustrativa. |
| Usuário atual | `GET /user/me` | Usuário com `id`, `name`, `email`; use o `id` somente se ele representar o profissional do atendimento. |
| Logout | `POST /user/logout` | Retorna `true`, limpa o cookie e revoga as sessões do usuário. |

Ao entrar na agenda, valide/reutilize a sessão existente. Em HTTP 401, limpe o estado de autenticação da aplicação e encaminhe para login, sem repetir requisições indefinidamente.

## 3. Envelope de resposta e erros

Sucesso:

```json
{ "data": { "id": 42 }, "error": null }
```

Erro de negócio:

```json
{
  "data": null,
  "error": {
    "code": "CONFLICT",
    "message": "Profissional já possui atendimento nesse horário."
  }
}
```

Desempacote `data` uma única vez. Com Axios sem interceptor de desempacotamento, os dados ficam em `response.data.data`. Com Fetch, em `(await response.json()).data`.

| HTTP | Tratamento no frontend |
| --- | --- |
| 200 | Sucesso em todas as operações da agenda, inclusive cadastro e cancelamento. |
| 400 | Exibir `error.message` e manter o formulário aberto (`VALIDATION_ERROR` nas validações de negócio). |
| 401 | Sessão ausente/inválida/expirada, ou credenciais inválidas no login. |
| 403 | Exibir acesso negado. |
| 404 | Registro não encontrado; atualizar a lista (`NOT_FOUND` nas regras de negócio). |
| 409 | Conflito; exibir mensagem, desfazer alteração visual e atualizar dados. |
| 500 | Exibir mensagem de falha sem indicar sucesso; permitir nova tentativa consciente. |

Também trate falha de rede/CORS e resposta não JSON. Não presuma que toda falha de infraestrutura terá o envelope acima.

## 4. Endpoints da agenda

| Operação | Método e rota | Corpo | `data` no sucesso |
| --- | --- | --- | --- |
| Listar período | `GET /appointment/list?start=...&end=...` | Nenhum | `Appointment[]` |
| Consultar detalhes | `GET /appointment/details/{id}` | Nenhum | `Appointment` |
| Criar | `POST /appointment/register` | Dados completos de criação | `Appointment` salvo |
| Editar | `POST /appointment/edit` | Dados completos, incluindo `id` | `Appointment` atualizado |
| Cancelar | `DELETE /appointment/delete/{id}` | Nenhum | `true` |
| Alterar status | `PATCH /appointment/{id}/status` | `{ "status": "CONFIRMADO" }` | `Appointment` atualizado |
| Reagendar | `PATCH /appointment/{id}/schedule` | `{ "start": "...", "end": "..." }` | `Appointment` atualizado |

### Consulta por período

```text
GET /appointment/list?start=2026-10-01T00:00:00&end=2026-11-01T00:00:00
```

`start` e `end` são opcionais; sem ambos, retorna todos os atendimentos. Quando ambos forem enviados, `end` deve ser posterior a `start`. A lista é ordenada por início e inclui cancelados.

O filtro retorna sobreposições: `atendimento.start < filtro.end` e `atendimento.end > filtro.start`. O limite final é exclusivo. Um atendimento que termina exatamente no início do período não aparece. Consulte o intervalo realmente visível do calendário, incluindo dias dos meses adjacentes quando exibidos.

Não existem paginação nem parâmetros de filtro por paciente, profissional, status ou busca textual. Faça esses filtros no frontend sobre o período carregado. A lista não é restrita automaticamente ao profissional autenticado. Ao navegar rapidamente entre períodos, descarte respostas antigas ou cancele requisições anteriores.

### Criar atendimento com paciente cadastrado

```json
{
  "patientId": 12,
  "start": "2026-10-10T09:00:00",
  "end": "2026-10-10T10:00:00",
  "status": "PENDENTE",
  "procedures": [{ "procedureId": 3 }],
  "professionalUserId": 7,
  "notes": "Retorno para avaliação"
}
```

Nome e CPF são preenchidos a partir do paciente quando omitidos. `title` omitido assume o nome do paciente.

### Criar atendimento avulso

```json
{
  "patientId": null,
  "patientName": "Paciente visitante",
  "patientCpf": null,
  "start": "2026-10-10T10:00:00",
  "end": "2026-10-10T11:00:00",
  "status": "PENDENTE",
  "procedures": [{ "procedureId": 3 }],
  "professionalUserId": null,
  "notes": null
}
```

Atendimento avulso não cria um cadastro de paciente. Sem profissional associado, não há bloqueio de conflito de horário.

### Exemplo de resposta de cadastro/detalhes/edição/PATCH

```json
{
  "data": {
    "id": 42,
    "code": "#0000042",
    "statusCode": 1,
    "status": "PENDENTE",
    "date": "2026-10-10T09:00:00",
    "start": "2026-10-10T09:00:00",
    "end": "2026-10-10T10:00:00",
    "title": "Paciente exemplo",
    "patientId": 12,
    "patientName": "Paciente exemplo",
    "patientCpf": null,
    "procedureIds": [3],
    "procedures": [{
      "id": 1,
      "procedureId": 3,
      "procedureCode": "#0000003",
      "description": "Consulta",
      "value": 100.00,
      "classification": "Prevenção"
    }],
    "professionalUserId": 7,
    "notes": "Retorno para avaliação"
  },
  "error": null
}
```

Na listagem, `data` contém um array desses objetos; uma lista vazia retorna `[]`. Trate datas ISO locais equivalentes mesmo que os segundos sejam omitidos na serialização.

### Editar: envie o estado completo

`POST /appointment/edit` não faz uma atualização parcial. Carregue detalhes, preencha o formulário e envie `id`, `start`, `end`, `status`, `patientId`, `patientName`, `patientCpf`, `title`, `procedures`, `professionalUserId` e `notes`, preservando os valores que não foram alterados.

Omitir `status`/`statusCode` redefine para PENDENTE; omitir `patientId` remove o vínculo; omitir `professionalUserId` e `notes` limpa esses campos. Omitir procedimentos causa erro. Para mudar apenas status ou horário, use os PATCH específicos.

Ao trocar de paciente cadastrado, atualize também nome, CPF e título derivados dele, ou omita os campos derivados para o backend recalculá-los. Não carregue os dados do paciente anterior no novo vínculo.

Preserve os objetos de `procedures` retornados, inclusive `id`, `procedureId`, `description`, `value` e `classification`, ao editar itens existentes. Eles representam a cópia histórica do procedimento; substituir tudo por IDs pode recarregar valores atuais do catálogo e perder esse histórico. `procedures[].id` identifica o item, enquanto `procedureId` identifica o catálogo; não são intercambiáveis. IDs dos itens são recalculados pela posição ao salvar.

### Status e cancelamento

| Status enviado | Código legado | Rótulo sugerido |
| --- | --- | --- |
| `PENDENTE` | 1 | Pendente |
| `CANCELADO` | 2 | Cancelado |
| `CONFIRMADO` | 3 | Confirmado |
| `REALIZADO` | 4 | Realizado |

Use as strings maiúsculas na API. Não use `statusCode=0` para agendamentos: esse código pertence ao conceito de cadastro ativo de pacientes/procedimentos.

O backend aceita qualquer um desses quatro status, sem uma máquina de transições restritiva. Reativar um cancelado pode gerar 409 se o horário estiver ocupado.

DELETE apenas define CANCELADO e retorna `{ "data": true, "error": null }`. O atendimento permanece na listagem e nos detalhes. Prefira a ação visual “Cancelar atendimento”; se houver filtro para ocultar cancelados, aplique-o explicitamente no frontend.

### Reagendar

```json
{
  "start": "2026-10-10T14:00:00",
  "end": "2026-10-10T15:00:00"
}
```

Envie ambos para `PATCH /appointment/42/schedule`, inclusive no redimensionamento. Em falha, reverta a posição/duração do evento; em sucesso, use o objeto retornado e recarregue o período atual. Se o calendário fornecer callback `revert()`, use-o na falha.

## 5. Regras de validação

- `start` e `end` obrigatórios no contrato moderno; fim estritamente posterior ao início.
- Datas são `LocalDateTime`: envie `YYYY-MM-DDTHH:mm:ss`, sem `Z` e sem offset como `-03:00`. Preserve o horário de parede da clínica. Não use `toISOString()` para montar estes payloads, pois ele converte para UTC.
- Se o calendário usar objetos `Date`, serialize seus componentes no fuso configurado para a clínica. Usar componentes locais do navegador só é correto se esse fuso coincidir. Não remova apenas o `Z` de uma string já convertida para UTC.
- Nome do paciente obrigatório, obtido de `patientName`, do paciente vinculado ou, como compatibilidade, de `title`; nome e título têm limite de 150 caracteres. Não envie string vazia para tentar acionar o preenchimento automático do nome.
- CPF é opcional para avulso; quando preenchido, passa pela validação dos dígitos verificadores e é normalizado para números. No paciente vinculado, um CPF vazio/nulo usa o CPF do cadastro.
- Pelo menos 1 e no máximo 200 procedimentos.
- `notes`: no máximo 4000 caracteres.
- Paciente inativo não pode ser selecionado em novo vínculo, mas pode ser preservado no atendimento que já o possui.
- Profissional informado deve existir e estar ativo.
- Só há bloqueio de sobreposição quando `professionalUserId` está informado; ele compara atendimentos não cancelados do mesmo profissional, inclusive realizados. Atendimentos consecutivos, cujo fim e início coincidem, são permitidos. Não há bloqueio equivalente por paciente.
- O backend não restringe horários comerciais, duração fixa ou datas passadas; não apresente essas restrições como regras da API.

Campos legados ainda aceitos: `date`, `title`, `procedureIds`, `statusCode`. Prefira `start`, `end`, `procedures`, `status`. `start` prevalece sobre `date`; `status` prevalece sobre `statusCode`; `procedures` prevalece sobre `procedureIds`. Apenas no caminho legado com `date` e sem `start`/`end`, o fim assume uma hora após o início.

## 6. Dados para os seletores

### Pacientes

`GET /patient/list` retorna `{ "data": [Patient], "error": null }`. Para o seletor, use `id`, `name`, `document` (CPF) e `statusCode`. Há outros campos cadastrais na resposta. `GET /patient/details/{id}` retorna o cadastro individual.

Filtre `statusCode === 0` para novas seleções; a lista inclui inativos (`1`). Envie `patientId` ao salvar. Se copiar dados para o formulário, mapeie `name → patientName` e `document → patientCpf`. Na edição, mantenha visível o paciente já associado mesmo quando estiver inativo.

### Procedimentos

`GET /procedure/list` retorna itens com `id`, `statusCode`, `name`, `value`, `type`, dentro do envelope. `GET /procedure/details/{id}` consulta um item.

Filtre `statusCode === 0` para adicionar itens. Para um novo item do catálogo, basta enviar `{ "procedureId": id }`; o backend copia `name → description`, `value → value` e `type → classification`. O catálogo não define a duração do atendimento.

Se a tela permitir procedimento avulso, envie:

```json
{
  "procedureId": null,
  "description": "Procedimento avulso",
  "value": 150.00,
  "classification": "Prevenção"
}
```

Descrição e classificação têm limite de 255 caracteres. O item aceita valor entre zero e 9999999999.99, com até duas casas decimais. Envie número JSON, nunca texto formatado como `R$ 150,00`. Itens antigos devem manter os dados históricos; procedimento inativo só pode ser preservado quando reconhecido como item anterior pela combinação de `id` e `procedureId`.

### Profissionais: limitação atual

Não existe `GET /user/list` nem rota de listagem de profissionais. `/user/me` fornece apenas o usuário autenticado. Use esse ID quando o usuário autenticado for de fato o profissional responsável; não associe automaticamente um recepcionista como profissional. O backend permite `professionalUserId: null`, mas nesse caso não verifica conflitos. Se a interface exigir escolher entre vários profissionais, informe a dependência de uma listagem no backend; não invente IDs nem opções fictícias.

## 7. Exemplo de serviço TypeScript com Fetch

Referência para adaptar ao cliente HTTP existente, sem criar um segundo mecanismo de autenticação. Os tipos de leitura abaixo descrevem os campos usados na agenda, não todos os campos dos cadastros.

```ts
type AppointmentStatus = 'PENDENTE' | 'CANCELADO' | 'CONFIRMADO' | 'REALIZADO';
type ApiEnvelope<T> = {
  data: T | null;
  error?: { code: string; message: string } | null;
};
type ProcedureItem = {
  id?: number | null;
  procedureId?: number | null;
  procedureCode?: string | null;
  description?: string | null;
  value?: number | null;
  classification?: string | null;
};
type AppointmentInput = {
  start: string;
  end: string;
  status: AppointmentStatus;
  patientId?: number | null;
  patientName?: string | null;
  patientCpf?: string | null;
  title?: string | null;
  procedures: ProcedureItem[];
  professionalUserId?: number | null;
  notes?: string | null;
  /** Somente leitura: orçamento de origem (POST /quotation/{id}/appointment). */
  quotationId?: number | null;
};
type Appointment = AppointmentInput & {
  id: number;
  code: string;
  statusCode: number;
  date: string;
  procedureIds: number[];
};
type PatientOption = {
  id: number; name: string; document: string; statusCode: number;
};
type ProcedureOption = {
  id: number; name: string; value: number; type: string; statusCode: number;
};

const API_URL = import.meta.env.VITE_API_URL.replace(/\/$/, '');

class ApiError extends Error {
  constructor(public status: number, public code: string, message: string) {
    super(message);
    this.name = 'ApiError';
  }
}

async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  headers.set('Accept', 'application/json');
  if (init.body != null) headers.set('Content-Type', 'application/json');
  const response = await fetch(`${API_URL}${path}`, {
    ...init, headers, credentials: 'include',
  });
  const body = await response.json().catch(() => null) as ApiEnvelope<T> | null;
  if (!response.ok || body?.error) {
    throw new ApiError(
      response.status,
      body?.error?.code ?? `HTTP_${response.status}`,
      body?.error?.message ?? 'Não foi possível concluir a operação.',
    );
  }
  if (body == null || body.data == null) {
    throw new ApiError(response.status, 'INVALID_RESPONSE', 'Resposta inesperada da API.');
  }
  return body.data;
}

const appointmentService = {
  list(start: string, end: string, signal?: AbortSignal) {
    const query = new URLSearchParams({ start, end });
    return api<Appointment[]>(`/appointment/list?${query}`, { signal });
  },
  details: (id: number) => api<Appointment>(`/appointment/details/${id}`),
  create: (body: AppointmentInput) => api<Appointment>('/appointment/register', {
    method: 'POST', body: JSON.stringify(body),
  }),
  edit: (body: AppointmentInput & { id: number }) => api<Appointment>('/appointment/edit', {
    method: 'POST', body: JSON.stringify(body),
  }),
  cancel: (id: number) => api<boolean>(`/appointment/delete/${id}`, { method: 'DELETE' }),
  changeStatus: (id: number, status: AppointmentStatus) =>
    api<Appointment>(`/appointment/${id}/status`, {
      method: 'PATCH', body: JSON.stringify({ status }),
    }),
  reschedule: (id: number, start: string, end: string) =>
    api<Appointment>(`/appointment/${id}/schedule`, {
      method: 'PATCH', body: JSON.stringify({ start, end }),
    }),
};

const loadPatients = () => api<PatientOption[]>('/patient/list');
const loadProcedures = () => api<ProcedureOption[]>('/procedure/list');
const loadCurrentUser = () => api<{ id: number; name: string; email: string }>('/user/me');
```

Integre `ApiError.status === 401` ao fluxo de sessão do projeto. Erros de rede são exceções do Fetch: exiba mensagem adequada; cancelamentos por `AbortController` não devem gerar alerta. Desabilite o botão de salvar enquanto a requisição estiver em andamento para evitar cadastros duplicados. Não faça retry automático de POST de cadastro após falha ambígua de rede.

## 8. Ligação com o calendário e fluxo da tela

1. Na entrada, recuperar sessão, carregar o período visível e buscar opções de pacientes/procedimentos conforme necessário.
2. Mapear `id` da API para o identificador do evento, `title` ou `patientName` para o texto, e `start`/`end` para os horários. Guardar o atendimento original nos metadados do evento. Se a biblioteca exigir ID string, usar `String(id)` e converter para número nas chamadas.
3. Configurar a interpretação de horário local da clínica na biblioteca. Estes são eventos com horário, não eventos de dia inteiro.
4. Ao clicar, buscar `/appointment/details/{id}` e abrir o formulário com os dados atuais.
5. Ao criar, enviar o payload e usar o ID/código retornados. Não gerar IDs ou códigos permanentes no frontend.
6. Ao editar, preservar os campos completos e itens históricos. Para ações isoladas, usar PATCH.
7. Após mutações, sincronizar com a resposta e invalidar/recarregar o período. Se o salvamento funcionar e a recarga falhar, informar que foi salvo, mas a atualização da lista falhou; não repetir o cadastro.
8. Em cancelamento, manter o registro com estilo apropriado ou aplicar o filtro visual de cancelados. Não esperar que desapareça da API.
9. Em drag/drop/resize, guardar o estado anterior; se falhar, reverter. Usar a mensagem de conflito fornecida pelo servidor.
10. Filtros locais e contadores devem refletir o período carregado; não apresentar esses números como totais globais.

Histórico por paciente: `GET /appointment/list?patientId={id}` (start/end opcionais) retorna os atendimentos do paciente, incluindo avulsos com CPF correspondente, ordenados do mais recente para o mais antigo. Toda listagem de atendimentos traz também `professionalName`.

## 9. Checklist de verificação no frontend

- Login define sessão; recarregar a página mantém acesso pela autenticação do backend.
- Dia/semana/mês consultam o período correto, sem deslocamento de horário.
- Lista vazia e falha de rede têm estados visuais distintos.
- Criar com paciente cadastrado e criar avulso funcionam; atualizar a página mantém os registros.
- Editar observações preserva paciente, profissional, status e itens históricos.
- Confirmação, realização e cancelamento refletem a resposta da API.
- Cancelado continua consultável e não bloqueia horário.
- Sobreposição para o mesmo profissional gera 409; atendimento consecutivo é aceito.
- Fim anterior/igual ao início e lista vazia de procedimentos geram mensagem de validação.
- Reagendamento persiste após recarga e reverte visualmente em caso de erro.
- Pacientes/procedimentos inativos não aparecem para nova seleção; vínculos históricos continuam visíveis.
- Sessão expirada leva ao login; requisições canceladas ao trocar período não exibem erro indevido.

## 10. Base de conferência e limites deste manual

Contrato extraído de `AppointmentController.kt`, `AppointmentUseCase.kt`, `AppointmentRepository.kt`, `Appointment.kt`, `ClinicalDtos.kt`, `ProcedureItems.kt`, controllers/cadastros de pacientes e procedimentos, `UserController.kt`, `UserUseCase.kt`, `CookieService.kt`, `Api.kt` e `application.properties`, sob `src/main`.

O teste existente `src/test/kotlin/org/pi/BackendFlowTest.kt` contém cenários de cadastro, conflito, reagendamento inválido/válido, mudança para REALIZADO e preservação do histórico de procedimentos. Esta entrega é documental, baseada na leitura do código e desses testes; não representa execução dos testes nem validação em uma instância em produção ou no projeto frontend.
