# Manual de integração de faturamento — frontend ↔ backend

Documento pronto para enviar inteiro ao chat do projeto frontend. Contrato conferido no código do backend em 23/10/2026. IDs, nomes e valores dos exemplos são ilustrativos.

## 1. Instrução para o chat do frontend

Substitua os dados fictícios da tela `/faturamento` (`BillingDemo.ts`) por chamadas reais a esta API. Crie `AccountService.ts` no padrão de `QuotationService.ts` e reutilize o cliente HTTP, o desempacotamento do envelope e o tratamento de sessão já existentes. Conecte as abas "Faturamento" e "Devedores", o detalhe da conta, "Faturar conta", "Registrar pagamento" e "Inativar conta". Exiba `error.message` ao usuário sem reescrevê-lo. Não invente endpoints nem campos. Implemente loading, lista vazia, falhas e sessão expirada. Ao terminar, rode as verificações do projeto e informe limitações que dependam do backend.

## 2. Configuração e autenticação

Idêntica aos demais módulos (ver `MANUAL_INTEGRACAO_ORCAMENTO.md`, seção 2):

- Sem prefixo `/api`; as rotas começam em `/account/...`. Dev: `http://localhost:9090`.
- Cookie JWT `HttpOnly`: use `credentials: "include"` (fetch) ou `withCredentials: true` (axios) em todas as chamadas.
- HTTP 401: limpar sessão e ir ao login, sem repetir a chamada automaticamente.
- Todas as rotas abaixo exigem usuário autenticado. Hoje qualquer usuário autenticado acessa; não há restrição por perfil.

## 3. Envelope e erros

Sucesso: `{ "data": <payload>, "error": null }`. Erro: `{ "data": null, "error": { "code": "...", "message": "..." } }`. As mensagens estão em português e prontas para exibição.

| HTTP | `error.code` | Quando |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` | Parcelas fora de 1–24, data de pagamento futura, `status` de filtro inválido, valor menor que 1 centavo por parcela |
| 401 | `UNAUTHORIZED` | Sem sessão ou sessão expirada |
| 404 | `ACCOUNT_NOT_FOUND` | Conta inexistente |
| 404 | `PAYMENT_NOT_FOUND` | Parcela inexistente ou de outra conta |
| 409 | `ACCOUNT_INVALID_STATUS` | Transição não permitida (faturar não pendente, pagar em conta não faturada, inativar conta já inativa) |
| 409 | `PAYMENT_ALREADY_PAID` | Parcela já paga |
| 409 | `CONFLICT` | Registro alterado por outra operação; recarregar os dados |

## 4. Ciclo de vida

```
atendimento vira CONFIRMADO ou REALIZADO
          │
          ▼
    [PENDENTE] ──faturar──► [FATURADO] ──(parcelas pagas uma a uma)
        │                       │
        └──────inativar─────────┴──► [INATIVO]  (terminal, só leitura)
```

- **A conta é criada pelo backend** quando um atendimento passa a `CONFIRMADO` ou `REALIZADO` (o que vier primeiro). Passar de `CONFIRMADO` para `REALIZADO` não cria uma segunda conta. O frontend nunca cria contas.
- A conta nasce `PENDENTE` com uma parcela à vista vencendo no dia da geração.
- Se o atendimento foi gerado a partir de um orçamento (`quotationId` preenchido), o total da conta é o total do orçamento; a diferença para a soma dos itens aparece como um procedimento “Desconto do orçamento #…” (`unitValue` negativo, `procedureId` nulo) ou “Ajuste do orçamento #…”.
- Se o atendimento voltar a `PENDENTE` ou for `CANCELADO` e a conta ainda estiver `PENDENTE`, ela é inativada automaticamente. Contas `FATURADO` são mantidas.
- Se o atendimento voltar a `CONFIRMADO`/`REALIZADO` depois disso, a conta inativada **não** é reativada.
- Os itens da conta são congelados no momento da geração: editar os procedimentos do atendimento depois de confirmado não altera a conta.
- Parcelas: `PENDENTE` → `PAGO`. Pagamento só é aceito com a conta `FATURADO`.
- **Devedor**: conta não inativa com ao menos uma parcela `PENDENTE` com `dueDate` anterior a hoje (fuso `America/Sao_Paulo`).

## 5. Objeto `ApiAccount`

Todos os endpoints de conta devolvem este formato (a lista devolve um array dele).

```json
{
  "id": 12,
  "code": "CTA-000012",
  "status": "FATURADO",
  "generatedAt": "2026-10-01",
  "invoicedAt": "2026-10-02",
  "patientId": 7,
  "patientName": "Maria Oliveira",
  "patientPhone": "(11) 98888-7777",
  "appointmentId": 33,
  "appointmentCode": "#0000033",
  "quotationId": 42,
  "totalValue": 450.00,
  "paidValue": 150.00,
  "openValue": 300.00,
  "overdueValue": 150.00,
  "procedures": [
    { "id": 1, "procedureId": 4, "description": "Restauração", "quantity": 2, "unitValue": 150.00 }
  ],
  "payments": [
    { "id": 1, "installmentNumber": 1, "dueDate": "2026-09-13", "value": 150.00, "status": "PAGO", "paidAt": "2026-09-13" },
    { "id": 2, "installmentNumber": 2, "dueDate": "2026-10-13", "value": 150.00, "status": "PENDENTE", "paidAt": null }
  ]
}
```

| Campo | Observações |
| --- | --- |
| `status` | `PENDENTE`, `FATURADO` ou `INATIVO`. No frontend: `Pendente`, `Faturado`, `Inativo` |
| `payments[].status` | `PENDENTE` ou `PAGO`. No frontend: `Pendente`, `Pago` |
| Datas | `YYYY-MM-DD`, sem hora nem fuso. Não converta com `new Date(str)` sem cuidado: isso desloca o dia por fuso. Faça o parse manual ou use `T00:00:00` local |
| Valores | Reais com 2 casas (JSON number). Converta para centavos no frontend com `Math.round(v * 100)` |
| `totalValue`, `paidValue`, `openValue`, `overdueValue` | Calculados no backend. `overdueValue` é `0` quando a conta está `INATIVO` |
| `patientId` | Pode ser `null` (atendimento sem paciente cadastrado). Use `patientName` para exibição |
| `patientPhone` | Primeiro preenchido entre `phoneNumber`, `commercialPhoneNumber` e `homePhoneNumber`; `null` se nenhum |
| `procedures` | Snapshot do momento da geração: mudar o preço do procedimento depois não altera a conta. `procedureId` pode ser `null` |
| `payments` | Ordenado por `installmentNumber` |

## 6. Endpoints

### 6.1 `GET /account/list`

Lista todas as contas, mais recentes primeiro (`generatedAt` desc). Uma única chamada alimenta as abas "Faturamento" e "Devedores".

Query opcional: `status` (`PENDENTE|FATURADO|INATIVO`) e `patientId`. Resposta: `data: ApiAccount[]` (`[]` quando vazio).

### 6.2 `GET /account/details/{id}`

Resposta: `data: ApiAccount`. Inexistente: 404 `ACCOUNT_NOT_FOUND`.

### 6.3 `PATCH /account/{id}/invoice`

Fatura uma conta `PENDENTE`. O corpo é **opcional**.

- Sem corpo, ou `{}`: mantém as parcelas atuais.
- Com `installments` e/ou `firstDueDate`: substitui as parcelas pendentes por parcelas mensais.

```json
{ "installments": 3, "firstDueDate": "2026-10-23" }
```

| Campo | Regra |
| --- | --- |
| `installments` | 1 a 24. Se omitido (com `firstDueDate` informado), vale 1 |
| `firstDueDate` | `YYYY-MM-DD`. Se omitido, vale hoje. Os meses seguintes usam o mesmo dia, ou o último dia do mês quando ele não existir |

A diferença de centavos fica na última parcela (100,00 em 3x = 33,33 + 33,33 + 33,34). Efeito: `status = FATURADO` e `invoicedAt = hoje`. Resposta: `ApiAccount` atualizada, já com os `id` das novas parcelas.

Erros: 409 `ACCOUNT_INVALID_STATUS` ("Apenas contas pendentes podem ser faturadas."); 400 para parcelas fora do intervalo.

### 6.4 `PATCH /account/{id}/payments/{paymentId}/pay`

Registra o pagamento de uma parcela. Corpo opcional: `{ "paidAt": "2026-10-23" }` (padrão: hoje; não pode ser futura, senão 400).

Use o `id` da parcela vindo de `payments[].id`. Resposta: `ApiAccount` atualizada. Substitua a conta no estado local por ela e recalcule o saldo e os devedores a partir dela.

Erros, nesta ordem de verificação:
1. 409 `ACCOUNT_INVALID_STATUS`: conta não faturada ("Pagamentos só podem ser registrados em contas faturadas.").
2. 404 `PAYMENT_NOT_FOUND`: parcela não pertence à conta.
3. 409 `PAYMENT_ALREADY_PAID`: "Esta parcela já foi paga."

### 6.5 `DELETE /account/delete/{id}`

Inativa a conta (soft delete: `status = INATIVO`, nada é apagado). Resposta: `data: true`; valide `=== true`. Conta já inativa: 409 `ACCOUNT_INVALID_STATUS`. Contas com parcelas pagas podem ser inativadas.

### 6.6 `GET /account/debtors` (opcional)

Mesmo formato de `ApiAccount[]`, só com contas não inativas e `overdueValue > 0`, ordenadas pela parcela vencida mais antiga. O mesmo resultado sai de `/account/list` filtrando no cliente; use este endpoint se preferir não filtrar localmente.

## 7. Mapeamento tela → API

| Ação na tela | Chamada |
| --- | --- |
| Carregar abas "Faturamento" e "Devedores" | `GET /account/list` (ou `/account/debtors` para a aba de devedores) |
| "Detalhes da conta" | `GET /account/details/{id}` |
| "Faturar conta" (conta Pendente) | `PATCH /account/{id}/invoice` |
| "Registrar pagamento" (parcela Pendente, conta Faturado) | `PATCH /account/{id}/payments/{paymentId}/pay` |
| "Inativar conta" | `DELETE /account/delete/{id}` |
| "Cobrança" (mensagem copiada) | Nenhuma chamada; usa `patientName`, `patientPhone`, `overdueValue` e `code` |

Habilitação dos botões: faturar só com `status === "PENDENTE"`; registrar pagamento só com conta `FATURADO` e parcela `PENDENTE`; inativar só com `status !== "INATIVO"`. O backend revalida tudo e responde 409 em caso de corrida, então trate o erro exibindo `error.message` e recarregue a conta.

## 8. Exemplo de serviço

```ts
const BASE = import.meta.env.VITE_API_URL;

async function call<T>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    ...init,
    credentials: "include",
    headers: { "Content-Type": "application/json", ...init.headers },
  });
  const body = await res.json().catch(() => null);
  if (!res.ok || body?.error || body?.data == null) {
    throw new Error(body?.error?.message ?? "Não foi possível concluir a operação.");
  }
  return body.data as T;
}

export const AccountService = {
  list: (params: { status?: string; patientId?: number } = {}) => {
    const q = new URLSearchParams(Object.entries(params).filter(([, v]) => v != null).map(([k, v]) => [k, String(v)]));
    return call<ApiAccount[]>(`/account/list${q.size ? `?${q}` : ""}`);
  },
  details: (id: number) => call<ApiAccount>(`/account/details/${id}`),
  invoice: (id: number, body?: { installments?: number; firstDueDate?: string }) =>
    call<ApiAccount>(`/account/${id}/invoice`, { method: "PATCH", body: body ? JSON.stringify(body) : undefined }),
  pay: (id: number, paymentId: number, paidAt?: string) =>
    call<ApiAccount>(`/account/${id}/payments/${paymentId}/pay`, { method: "PATCH", body: paidAt ? JSON.stringify({ paidAt }) : undefined }),
  inactivate: (id: number) => call<boolean>(`/account/delete/${id}`, { method: "DELETE" }),
};
```

Em uma resposta 401, trate a sessão expirada conforme o padrão já usado no projeto, antes de lançar o erro genérico.

## 9. Limitações atuais

- Não há estorno de pagamento (`PAGO` → `PENDENTE`).
- Não há endpoint para criar ou editar contas manualmente; elas nascem dos atendimentos `CONFIRMADO`/`REALIZADO`.
- Não há paginação: a lista devolve todas as contas.
- Permissões por perfil ainda não existem.
