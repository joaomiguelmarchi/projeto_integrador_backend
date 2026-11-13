# Manual de integração de orçamento — frontend ↔ backend

Documento pronto para enviar inteiro ao chat do projeto frontend. Contrato conferido no código do backend em 06/10/2026. IDs, nomes e valores dos exemplos são ilustrativos; substitua pelos registros reais do ambiente.

## 1. Instrução para o chat do frontend

Implemente a integração da tela de orçamentos existente com a API deste manual. Primeiro inspecione os componentes, formulários, autenticação, cliente HTTP e eventual geração de PDF do frontend. Reutilize os padrões existentes e preserve o layout. Substitua mocks e persistência local por chamadas reais para listar, consultar, criar, editar, aprovar, rejeitar, inativar e reativar orçamentos. Conecte os seletores aos cadastros de pacientes e procedimentos. Preserve os itens históricos, respeite as regras do total e as transições de status. Implemente loading, lista vazia, falhas e sessão expirada. Não invente endpoints nem campos persistidos. Se houver PDF, gere-o no frontend usando os dados salvos. Ao terminar, execute as verificações disponíveis no projeto e informe limitações que dependam do backend.

## 2. Configuração e autenticação

| Configuração | Valor atual |
| --- | --- |
| API em desenvolvimento | `http://localhost:9090` (`gradlew.bat quarkusDev` no Windows) |
| Porta fora do perfil dev | `9000`; em contêiner/proxy, usar a URL externa do ambiente |
| Prefixo das rotas | Nenhum `/api`; usar diretamente `/quotation/...` |
| Swagger local | `http://localhost:9090/q/swagger-ui` |
| Exemplo para Vite | `.env.local`: `VITE_API_URL=http://localhost:9090` |
| Origens CORS permitidas | `http://localhost:5173` e `http://127.0.0.1:5173` |

As rotas de orçamento, pacientes e procedimentos exigem autenticação. Reutilize a sessão existente. O backend usa JWT em cookie `HttpOnly`, `SameSite=Strict`, com nome definido em `COOKIE_NAME`.

- Fetch: `credentials: "include"` em todas as chamadas, inclusive login.
- Axios: `withCredentials: true` no cliente HTTP.
- Use o mesmo hostname no front e na API; não misture `localhost` com `127.0.0.1`.
- Outra origem de frontend exige configuração de CORS/proxy e compatibilidade com a política do cookie.
- Não tente ler o cookie em JavaScript nem substituir este fluxo por token apenas em localStorage ou header Bearer.

Rotas auxiliares de sessão:

| Método e rota | Corpo | Resposta |
| --- | --- | --- |
| `POST /user/login` | `{ "email": "usuario@exemplo.com", "password": "senha" }` | Envelope com `data.token`, `data.expiration` em segundos e cookie definido pelo servidor |
| `GET /user/me` | Nenhum | Envelope com dados do usuário, incluindo `id`, `name`, `email` |
| `POST /user/logout` | Nenhum | `data: true`, limpeza do cookie e revogação das sessões do usuário |

Em HTTP 401, limpe o estado de autenticação da aplicação e encaminhe ao login. Não entre em loop de repetição automática.

## 3. Envelope e códigos HTTP

Sucesso:

```json
{ "data": {}, "error": null }
```

Erro de negócio:

```json
{
  "data": null,
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Somente orçamentos pendentes podem ser aprovados ou rejeitados."
  }
}
```

Com Axios sem interceptor de desempacotamento, os dados ficam em `response.data.data`. Com Fetch, leia o JSON e depois seu campo `data`. Desempacote apenas uma vez.

| HTTP | Significado e tratamento |
| --- | --- |
| 200 | Sucesso em todas as operações de orçamento, inclusive criação e DELETE |
| 400 | Dados ou transição inválidos; exibir `error.message` e manter o formulário |
| 401 | Autenticação ausente/inválida/expirada |
| 403 | Acesso negado |
| 404 | Orçamento, paciente ou procedimento inexistente; regras de negócio usam `NOT_FOUND` |
| 409 | Conflito, inclusive alteração concorrente detectada; recarregar dados antes de tentar novamente |
| 500 | Falha inesperada; não apresentar como sucesso |

Trate também falhas de rede/CORS e respostas sem JSON. Nem todo erro de infraestrutura terá o envelope acima. As validações de negócio usam `VALIDATION_ERROR`; não dependa apenas do código textual para identificar 401/403.

## 4. Endpoints de orçamento

| Ação | Método e rota | Corpo | Conteúdo de `data` |
| --- | --- | --- | --- |
| Listar | `GET /quotation/list` | Nenhum | `Quotation[]` |
| Detalhar | `GET /quotation/details/{id}` | Nenhum | `Quotation` |
| Criar | `POST /quotation/register` | Payload de criação | `Quotation` salvo |
| Editar | `POST /quotation/edit` | Payload completo com `id` | `Quotation` atualizado |
| Alterar status | `PATCH /quotation/{id}/status` | `{ "status": "APROVADO" }` | `Quotation` atualizado |
| Inativar | `DELETE /quotation/delete/{id}` | Nenhum | `true` |
| Gerar agendamento | `POST /quotation/{id}/appointment` | `{ "start": "...", "end": "..." }` | `Appointment` criado |

Os IDs de orçamento são numéricos (`Long` no backend). `code`, como `#0000042`, é um identificador de exibição gerado pelo backend; não use esse texto no lugar de `{id}`.

### Listagem e detalhes

`GET /quotation/list` retorna todos os orçamentos, incluindo inativos, por ID decrescente. Lista vazia: `{ "data": [], "error": null }`.

Não há paginação nem filtros por status, paciente, data ou texto na API. Faça busca, filtros, ordenação alternativa e paginação visual no frontend sobre a lista carregada. A consulta não filtra automaticamente pelo usuário criador.

Use detalhes para abrir edição/visualização com os dados mais recentes. Exemplo de resposta de detalhes, criação, edição ou mudança de status:

```json
{
  "data": {
    "id": 42,
    "code": "#0000042",
    "patientId": null,
    "patientName": "Paciente visitante",
    "patientCpf": null,
    "status": "PENDENTE",
    "generationDate": "2026-10-06",
    "totalValue": 250.00,
    "procedures": [
      {
        "id": 1,
        "procedureId": 3,
        "procedureCode": "#0000003",
        "description": "Consulta",
        "value": 100.00,
        "classification": "Prevenção"
      },
      {
        "id": 2,
        "procedureId": null,
        "procedureCode": null,
        "description": "Procedimento avulso",
        "value": 150.00,
        "classification": "Prevenção"
      }
    ]
  },
  "error": null
}
```

## 5. Criar orçamento

### Paciente cadastrado e cálculo automático

Enviar para `POST /quotation/register`:

```json
{
  "patientId": 12,
  "status": "PENDENTE",
  "generationDate": "2026-10-06",
  "totalValue": 0,
  "procedures": [{ "procedureId": 3 }]
}
```

O backend busca nome e CPF do paciente e copia os dados do procedimento. `totalValue: 0` solicita soma dos itens. O retorno contém os valores efetivamente salvos.

### Paciente avulso e itens mistos

```json
{
  "patientId": null,
  "patientName": "Paciente visitante",
  "patientCpf": null,
  "status": "PENDENTE",
  "generationDate": "2026-10-06",
  "totalValue": 0,
  "procedures": [
    { "procedureId": 3 },
    {
      "procedureId": null,
      "description": "Procedimento avulso",
      "value": 150.00,
      "classification": "Prevenção"
    }
  ]
}
```

Avulso não cria cadastro de paciente. Se quiser vinculá-lo a um cadastro existente, envie seu `patientId`.

### Sem procedimentos e com total manual

```json
{
  "patientName": "Paciente visitante",
  "status": "PENDENTE",
  "generationDate": "2026-10-06",
  "totalValue": 500.00,
  "procedures": []
}
```

Esse cenário é aceito: orçamento sem itens exige total estritamente positivo.

## 6. Campos e validações

| Campo | Regra |
| --- | --- |
| `id` | Obrigatório na edição; usar o retornado pelo backend |
| `patientId` | Opcional; quando informado, deve existir |
| `patientName` | Obrigatório após resolver o cadastro; até 255 caracteres; preenchido pelo paciente quando omitido/nulo |
| `patientCpf` | Opcional no avulso; quando preenchido, deve ser CPF válido; retorna normalizado para dígitos |
| `status` | `PENDENTE`, `APROVADO`, `REJEITADO` ou `INATIVO`; omitido/nulo assume PENDENTE |
| `generationDate` | Data `YYYY-MM-DD`, sem hora/fuso; criação omitida usa a data atual do servidor; edição omitida preserva a data anterior |
| `totalValue` | Obrigatório, não nulo, entre 0 e 9999999999.99, representável com até duas casas decimais |
| `procedures` | Array, até 200 itens; omissão equivale a lista vazia; não envie `null` |
| `code` | Gerado no retorno; não é campo de entrada necessário |

Nome vazio não aciona fallback para o cadastro: envie nome válido ou omita o campo. CPF vazio/nulo com paciente vinculado usa o CPF cadastrado; não limpa esse CPF.

Neste módulo, o backend verifica a existência do paciente, mas não bloqueia paciente inativo. Como escolha de interface, prefira ativos em novas seleções e mantenha vínculos históricos visíveis. Não descreva essa preferência como validação obrigatória da API.

`generationDate` é uma data civil. Preserve a string `YYYY-MM-DD` no formulário. Evite converter por UTC ou formatar `new Date('YYYY-MM-DD')` no fuso local, o que pode deslocar o dia. Se omitir na criação, a data usada depende do relógio/fuso do servidor, não do navegador.

### Regra do total: atenção na edição

| Itens | `totalValue` enviado | Resultado |
| --- | --- | --- |
| Um ou mais | `0` | Soma os valores validados dos itens |
| Um ou mais | Positivo | Preserva o total manual, mesmo diferente da soma |
| Nenhum | Positivo | Aceita o total manual |
| Nenhum | `0` | 400: `Informe itens ou um total maior que zero.` |
| Qualquer | Ausente, nulo, negativo ou acima do limite | Erro de validação |

A soma também deve respeitar o limite monetário. Com itens de valor zero, total calculado zero é aceito. A API não possui flag de “total automático”: ela retorna somente o total final. Portanto, ao editar itens e reenviar o total positivo anterior, o backend mantém esse total, sem recalcular. Para recalcular, envie explicitamente `totalValue: 0`. Não deduza com certeza o modo original apenas por comparar total e soma.

Se a tela já permitir ajuste manual, preserve essa possibilidade e deixe clara a ação de recalcular. Faça cálculos de prévia em centavos ou com a biblioteca decimal do projeto; exiba o valor salvo retornado pela API. Envie números JSON, não textos como `R$ 150,00`.

### Procedimentos e preservação histórica

Um item de catálogo novo pode enviar apenas `{ "procedureId": 3 }`. O backend copia `name → description`, `value → value`, `type → classification` e gera `procedureCode`.

Um item avulso, sem `procedureId`, precisa de `description`, `value` e `classification`. Descrição e classificação são obrigatórias, com até 255 caracteres. O valor segue o limite monetário e pode ser zero. Na validação do item de orçamento, classificação é texto obrigatório; não há enum específico nessa camada. Prefira os valores existentes no catálogo/interface.

Cada item retornado tem dois IDs com funções diferentes:

- `id`: identifica o item dentro do orçamento, recalculado pela posição ao salvar.
- `procedureId`: identifica o registro do catálogo, podendo ser nulo no avulso.

Na edição, preserve os objetos retornados, incluindo `id`, `procedureId`, `description`, `value` e `classification`. O backend reconhece o item anterior pela combinação de `id` e `procedureId`. Valores explícitos no payload prevalecem; depois vêm os valores históricos reconhecidos e, por último, os atuais do catálogo.

Não substitua indiscriminadamente itens antigos por `{ procedureId }`: isso pode perder preços/descrições históricos. Procedimento inativo não pode ser adicionado como novo item, mas pode ser preservado quando reconhecido como item anterior. Recarregue a resposta após salvar, pois os IDs internos dos itens podem mudar.

Não existem campos de quantidade, desconto por item, parcelas, forma de pagamento ou observações no DTO de orçamento. Se a interface tiver esses campos, não prometa persistência deles: registre a dependência de contrato adicional.

## 7. Editar orçamento completo

`POST /quotation/edit` exige `id` no corpo; não existe `PUT /quotation/{id}`. Exemplo preservando um item histórico:

```json
{
  "id": 42,
  "patientId": null,
  "patientName": "Paciente visitante",
  "patientCpf": null,
  "status": "PENDENTE",
  "generationDate": "2026-10-06",
  "totalValue": 100.00,
  "procedures": [
    {
      "id": 1,
      "procedureId": 3,
      "procedureCode": "#0000003",
      "description": "Consulta",
      "value": 100.00,
      "classification": "Prevenção"
    }
  ]
}
```

A edição não é parcial. Envie o estado completo do formulário:

- Omitir `patientId` remove o vínculo com o cadastro.
- Omitir nome/CPF não preserva automaticamente os dados avulsos anteriores; o backend resolve os valores usando o payload e o paciente vinculado.
- Omitir `procedures` substitui os itens por lista vazia, se o total permitir salvar.
- Omitir `totalValue` provoca erro.
- Omitir `status` redefine para PENDENTE, inclusive reabrindo um orçamento aprovado/rejeitado/inativo quando a transição permitir.
- Omitir `generationDate` preserva a data na edição, mas enviá-la explicitamente ajuda a representar o formulário completo.

Ao trocar o paciente, atualize nome e CPF juntos ou omita os campos derivados para o backend buscar os do novo cadastro. Não envie dados do paciente anterior com o novo ID.

O backend não torna o conteúdo imutável após aprovação/rejeição: é possível editar mantendo o mesmo status. Caso a interface limite essa ação, trate como regra da interface. Para alterar somente status, use PATCH para evitar substituir campos por acidente.

## 8. Status, inativação e reativação

Enviar, por exemplo, para `PATCH /quotation/42/status`:

```json
{ "status": "APROVADO" }
```

Use strings maiúsculas; orçamento não possui `statusCode` numérico.

| Status atual | Próximos status aceitos |
| --- | --- |
| `PENDENTE` | PENDENTE, APROVADO, REJEITADO, INATIVO |
| `APROVADO` | APROVADO, PENDENTE, INATIVO |
| `REJEITADO` | REJEITADO, PENDENTE, INATIVO |
| `INATIVO` | INATIVO, PENDENTE |

Reenviar o mesmo status é aceito. Para passar de aprovado para rejeitado, ou o inverso, primeiro reabra como PENDENTE. Para aprovar/rejeitar um inativo, primeiro reative como PENDENTE. Essas regras também se aplicam ao `status` enviado na edição completa.

Na criação, a entidade começa PENDENTE; o backend também aceita os outros status válidos nessa primeira gravação. O fluxo usual da tela deve criar como PENDENTE.

`DELETE /quotation/delete/42` aplica INATIVO e retorna:

```json
{ "data": true, "error": null }
```

Não há exclusão física: o orçamento continua nos detalhes e na lista. Use “Inativar orçamento” como rótulo quando possível. Se a tela ocultar inativos, aplique o filtro explicitamente. Reativação usa `PATCH /quotation/42/status` com `{ "status": "PENDENTE" }`.

Aprovar **não** cria automaticamente atendimento, cobrança ou pagamento. A conversão é uma ação explícita do usuário.

### Gerar agendamento a partir do orçamento

```
POST /quotation/42/appointment
{ "start": "2026-12-01T09:00:00", "end": "2026-12-01T10:00:00" }
```

Resposta: o `Appointment` criado (mesmo formato de `/appointment/details`), com `status` `PENDENTE` e `quotationId` = 42.

- Somente orçamentos `APROVADO`; caso contrário, 409 `QUOTATION_NOT_APPROVED`.
- Um orçamento tem no máximo **um atendimento ativo** (não `CANCELADO`). Nova tentativa retorna 409 `QUOTATION_ALREADY_SCHEDULED`. Se o atendimento gerado for cancelado, o orçamento pode ser convertido novamente.
- `start` e `end` são obrigatórios (ISO 8601 sem fuso) e `end` deve ser posterior a `start` (400 `VALIDATION_ERROR`). Paciente inativo também retorna 400.
- Paciente, nome, CPF e itens são copiados do orçamento, preservando os valores históricos. Orçamento sem itens gera um item único “Orçamento #0000042” com o valor total.
- O atendimento nasce sem profissional e sem observações; complete-os pela edição do atendimento (`POST /appointment/edit`), que mantém o vínculo com o orçamento.
- Quando o atendimento passar a `CONFIRMADO` ou `REALIZADO`, a conta gerada cobra o **valor total do orçamento**: a diferença entre o total e a soma dos itens entra como linha “Desconto do orçamento #…” (valor negativo) ou “Ajuste do orçamento #…”.
- Alterar o status do orçamento depois da conversão não altera nem cancela o atendimento.

`Quotation.appointmentId` (somente leitura) traz o ID do atendimento ativo gerado, ou `null`. Use-o para esconder o botão “Gerar agendamento” e para linkar o atendimento.

## 9. Seletores de pacientes e procedimentos

| Dados | Endpoint | Campos úteis dentro de `data` |
| --- | --- | --- |
| Pacientes | `GET /patient/list` | Array com `id`, `name`, `document`, `statusCode` e outros dados cadastrais |
| Paciente individual | `GET /patient/details/{id}` | Cadastro individual |
| Procedimentos | `GET /procedure/list` | Array com `id`, `name`, `value`, `type`, `statusCode` |
| Procedimento individual | `GET /procedure/details/{id}` | Cadastro individual |

As listas incluem ativos (`statusCode: 0`) e inativos (`1`). Para novas escolhas, filtre ativos. Mantenha itens e vínculos históricos na edição, mesmo que não estejam nas opções ativas.

Mapeie paciente: `id → patientId`, `name → patientName`, `document → patientCpf`. Mapeie procedimento: `id → procedureId`, `name → description`, `value → value`, `type → classification`. Para novo item, enviar apenas `procedureId` permite que o backend resolva os demais valores.

## 10. Serviço TypeScript de referência

Adapte ao cliente HTTP existente. Este exemplo usa Fetch e variável de ambiente Vite; não é necessário instalar outra biblioteca nem duplicar a autenticação do projeto.

```ts
type QuotationStatus = 'PENDENTE' | 'APROVADO' | 'REJEITADO' | 'INATIVO';
type ProcedureItemInput = {
  id?: number | null;
  procedureId?: number | null;
  procedureCode?: string | null;
  description?: string | null;
  value?: number | null;
  classification?: string | null;
};
type SavedProcedureItem = {
  id: number;
  procedureId: number | null;
  procedureCode: string | null;
  description: string;
  value: number;
  classification: string;
};
type QuotationInput = {
  patientId?: number | null;
  patientName?: string | null;
  patientCpf?: string | null;
  status: QuotationStatus;
  generationDate?: string | null;
  totalValue: number;
  procedures: ProcedureItemInput[];
};
type Quotation = {
  id: number;
  code: string;
  patientId: number | null;
  patientName: string;
  patientCpf: string | null;
  status: QuotationStatus;
  generationDate: string;
  totalValue: number;
  procedures: SavedProcedureItem[];
};
type ApiEnvelope<T> = {
  data: T | null;
  error?: { code: string; message: string } | null;
};

const baseUrl = import.meta.env.VITE_API_URL;
if (!baseUrl) throw new Error('Configure VITE_API_URL.');
const API_URL = baseUrl.replace(/\/$/, '');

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

const quotationService = {
  list: (signal?: AbortSignal) => api<Quotation[]>('/quotation/list', { signal }),
  details: (id: number) => api<Quotation>(`/quotation/details/${id}`),
  create: (body: QuotationInput) => api<Quotation>('/quotation/register', {
    method: 'POST', body: JSON.stringify(body),
  }),
  edit: (body: QuotationInput & { id: number }) => api<Quotation>('/quotation/edit', {
    method: 'POST', body: JSON.stringify(body),
  }),
  changeStatus: (id: number, status: QuotationStatus) =>
    api<Quotation>(`/quotation/${id}/status`, {
      method: 'PATCH', body: JSON.stringify({ status }),
    }),
  inactivate: (id: number) => api<boolean>(`/quotation/delete/${id}`, {
    method: 'DELETE',
  }),
};

type PatientOption = { id: number; name: string; document: string; statusCode: number };
type ProcedureOption = {
  id: number; name: string; value: number; type: string; statusCode: number;
};
const loadPatients = () => api<PatientOption[]>('/patient/list');
const loadProcedures = () => api<ProcedureOption[]>('/procedure/list');
```

Integre `ApiError.status === 401` ao tratamento central da sessão. Capture falhas de rede para exibir mensagem adequada. Se cancelar uma requisição ao desmontar a tela, não exiba `AbortError` como falha ao usuário.

## 11. Fluxo recomendado e PDF

1. Carregar a lista com estado de loading, vazio e erro distintos; buscar opções dos formulários conforme necessário.
2. Abrir detalhes antes de editar; copiar o DTO para o estado do formulário sem perder itens históricos.
3. Validar campos e valores, desabilitar salvar durante a requisição e enviar o payload completo.
4. Usar o objeto retornado como resultado salvo e atualizar/invalidate a lista. Não gerar ID/código definitivo no frontend.
5. Em aprovação/rejeição/reativação, usar PATCH e atualizar o status somente quando houver sucesso; se usar atualização otimista, reverter em falha.
6. Após inativação, recarregar ou marcar o item INATIVO localmente, respeitando os filtros da tela.
7. Se salvar funcionar, mas atualizar a lista falhar, informar que o registro foi salvo e oferecer recarga. Não repetir o cadastro automaticamente, pois não há chave de idempotência documentada.

Não existe endpoint de PDF de orçamento. Se a tela já gerar/imprimir PDF, mantenha a geração no frontend com o DTO persistido, preferencialmente consultado pelos detalhes. Use `code`, data, paciente, status, itens históricos e `totalValue` retornado. Não substitua o total por uma soma local: pode haver um total manual diferente. Não busque preços atuais do catálogo para reconstruir os itens do documento.

Não há endpoint específico para envio do orçamento por e-mail/WhatsApp, link público de aprovação, assinatura, vencimento ou pagamento. Trate essas funções, se exigidas pela interface, como necessidades adicionais de produto/contrato.

## 12. Checklist de verificação no frontend

- Login e recarga de página mantêm acesso via cookie; sessão expirada leva ao login.
- Listagem renderiza dados reais, lista vazia, falhas e inativos de acordo com o filtro visual.
- Criar com paciente cadastrado e avulso funciona e persiste após recarga.
- Total zero com itens calcula a soma; total positivo diferente da soma permanece manual.
- Sem itens, total positivo funciona; total zero apresenta validação.
- `totalValue` ausente/nulo, negativo ou inválido não é apresentado como sucesso.
- Editar preserva paciente, CPF, data, status e valores históricos que não foram alterados.
- Alterar itens e pedir recálculo envia zero; preservar total manual envia o valor positivo.
- Procedimento novo inativo é bloqueado; item histórico inativo mantém seus identificadores.
- Aprovar/rejeitar um pendente funciona; transições diretas inválidas apresentam a mensagem do servidor.
- Inativar mantém detalhes acessíveis; reativar volta para PENDENTE.
- Data civil permanece no mesmo dia na tela, payload e PDF.
- PDF, se existente, corresponde aos dados salvos, inclusive total manual e código real.
- Clique duplo em salvar não cria duas requisições simultâneas; falha de atualização da lista não repete criação.

## 13. Fontes e alcance da conferência

Manual baseado em `src/main/kotlin/org/pi/controller/QuotationController.kt`, `usecase/QuotationUseCase.kt`, `model/ClinicalDtos.kt`, `repository/QuotationJPA.kt`, `service/ProcedureItems.kt`, `utils/Api.kt`, controllers/modelos/repositórios de pacientes e procedimentos, autenticação e `src/main/resources/application.properties`.

O teste existente `src/test/kotlin/org/pi/BackendFlowTest.kt` contém cenários de criação com soma automática, aprovação, inativação, rejeição de aprovação direta de inativo, reativação e preservação de valor histórico após alteração do catálogo.

Esta entrega é documental, baseada na leitura do código e dos testes existentes. Não foram executados testes nem chamadas em uma instância da API; o projeto frontend não foi inspecionado nesta tarefa. As verificações do checklist devem ser realizadas durante a integração.
