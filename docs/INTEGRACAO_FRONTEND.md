# Integração SmileHub

Implementação em Kotlin/Quarkus. O guia do front foi tratado como referência de contrato; não há código Vue neste repositório. Orçamentos, agenda e prontuário ainda precisam ser conectados no frontend.

## Execução

- Desenvolvimento: `./gradlew quarkusDev`, porta 9090.
- Docker Compose: porta externa 9090 mapeada para 9000 no contêiner.
- Configure as variáveis já usadas no projeto: DB_PROTOCOL=mysql, DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASS, AUTH_ISSUER, COOKIE_NAME e credenciais RESEND.
- As chaves privadas/públicas de produção continuam em `src/main/resources/jwt`, ignoradas pelo Git. As chaves em `src/test/resources` são exclusivamente de teste.
- Testes: `./gradlew test`. Usam H2 em memória, chaves de teste e serviço de e-mail simulado; não utilizam o banco nem o Resend reais.
- Se o Java no Windows apresentar `Unable to establish loopback connection`, configure temporariamente JAVA_TOOL_OPTIONS com `-Djdk.net.unixdomain.tmpdir=<caminho absoluto do projeto>` antes de executar o Gradle.
- Swagger: `/q/swagger-ui`.

## Atualização de banco existente

O projeto mantém a estratégia Hibernate `update`. Novas instalações recebem as novas tabelas/colunas; para banco existente, use a lista em `ATUALIZACAO_BANCO.md` antes de liberar a versão. Os testes H2 não substituem a verificação dessa atualização no MySQL.

## Contrato geral

JSON: `{ "data": ..., "error": null }`. Erros: `{ "data": null, "error": { "code": "...", "message": "..." } }`.

HTTP: 400 validação, 401 autenticação, 403 acesso negado, 404 inexistente, 409 conflito e 500 falha inesperada. Datas: YYYY-MM-DD. Horários de agenda: ISO 8601 sem fuso, no horário local da clínica; não enviar o sufixo Z. Valores monetários têm até duas casas decimais.

Axios deve usar a URL base da API e `withCredentials: true`. CORS permite localhost:5173 e 127.0.0.1:5173, incluindo PATCH. Use o mesmo hostname para front/API por causa do cookie SameSite=Strict.

## Autenticação

- POST /user/create: name, email, password. Mantido o cadastro público existente.
- POST /user/login: email, password. Retorna data.token/data.expiration (segundos) e define cookie HTTP-only.
- GET /user/me: id, name, email. Consulte após o login para preencher o usuário no frontend.
- POST /user/logout: limpa cookie e revoga todas as sessões do usuário.
- POST /user/password-recovery/request: email. Resposta genérica data=true, inclusive para e-mail inexistente.
- POST /user/password-recovery/reset: token, password. Token aleatório, armazenado como hash, expira em 30 minutos e tem uso único.
- POST /user/recover_password: alias compatível com o endpoint antigo de solicitação.
- POST /user/change_password: newPassword, exige login. Revoga sessões após a troca.

Senha: mínimo 6 caracteres, máximo 72 bytes UTF-8. O reset invalida todos os tokens de recuperação pendentes e todas as sessões. O link usa PASSWORD_RECOVERY_URL (padrão http://localhost:5173/redefinirSenha) com query token.

Envios são enfileirados após o commit. A fila é local e em memória: uma parada pode perder e-mails pendentes; falhas de envio ficam no log e o usuário pode solicitar novamente.

## Pacientes e procedimentos

Mantidos GET /patient/list, GET /patient/details/{id}, POST /patient/register, POST /patient/edit e DELETE /patient/delete/{id}. Mesmas rotas sob /procedure.

- Listas incluem ativos e inativos; statusCode 0 ativo e 1 inativo.
- Cadastro força ativo; edição recebe o DTO completo, inclusive id/statusCode.
- DELETE inativa, preservando histórico.
- Pacientes: CPF validado e normalizado, CPF único, e-mail normalizado, idade calculada. Idade zero é aceita.
- Procedimentos: name, type e value positivos. Classificações seguem as dez opções do guia.

## Orçamentos

GET /quotation/list; GET /quotation/details/{id}; POST /quotation/register; POST /quotation/edit; DELETE /quotation/delete/{id}; PATCH /quotation/{id}/status.

Cadastro exemplo:

```json
{
  "patientName": "Visitante",
  "patientId": null,
  "patientCpf": null,
  "status": "PENDENTE",
  "generationDate": "2026-09-11",
  "totalValue": 0,
  "procedures": [{"procedureId": 1}]
}
```

Itens retornam id, procedureId, procedureCode, description, value e classification. Quando só procedureId é enviado, o backend copia o catálogo. A cópia fica preservada mesmo após alterações no catálogo. Também são aceitos itens avulsos com descrição, valor e classificação.

Total zero com itens é calculado; total manual positivo é preservado. Sem itens, o total precisa ser positivo. Status: PENDENTE, APROVADO, REJEITADO, INATIVO. Aprovação/rejeição partem de pendente; reativação de inativo exige pendente.

PATCH status recebe `{"status":"APROVADO"}`. O PDF continua sendo gerado no frontend com os dados persistidos; não foi criado endpoint de PDF.

## Agenda

GET /appointment/list?start=2026-09-01T00:00:00&end=2026-10-01T00:00:00 retorna eventos que se sobrepõem ao intervalo (fim exclusivo).
GET /appointment/details/{id}; POST /appointment/register; POST /appointment/edit; DELETE /appointment/delete/{id}; PATCH /appointment/{id}/status; PATCH /appointment/{id}/schedule.

```json
{
  "patientName": "Visitante",
  "patientId": null,
  "patientCpf": null,
  "start": "2026-09-15T09:00:00",
  "end": "2026-09-15T10:00:00",
  "status": "PENDENTE",
  "procedures": [{"procedureId": 1}],
  "professionalUserId": null,
  "notes": null
}
```

Status: PENDENTE, CONFIRMADO, REALIZADO, CANCELADO. DELETE cancela, sem apagar histórico. Um procedimento é obrigatório. Quando professionalUserId é informado, conflitos de horário são bloqueados. O profissional pode ser obtido por /user/me. Horários de eventos cancelados não bloqueiam reservas.

PATCH schedule recebe start/end. PATCH status recebe status. Na edição envie o DTO completo. Os campos antigos date/title/procedureIds/statusCode continuam aceitos: date sem start/end assume duração de uma hora; statusCode 1=pendente, 2=cancelado, 3=confirmado, 4=realizado.

## Prontuário

- GET /patient-record/{patientId}: tipo, anamneses, metadados de exames e histórico.
- POST /patient-record/{patientId}/anamnesis: selectedAnamnesisType (adult/pediatric), adultAnamnesis e pediatricAnamnesis. Envie as duas estruturas; a operação substitui o conjunto.
- GET /patient-record/{patientId}/attendances: histórico real por paciente, incluindo atendimentos avulsos com CPF correspondente.
- POST /patient-record/{patientId}/exams: multipart/form-data com file, type, date e notes opcional.
- DELETE /patient-record/{patientId}/exams/{examId}.
- GET /patient-record/{patientId}/exams/{examId}/file: binário autenticado.

As estruturas de anamnese mantêm os campos do guia. Respostas em responses usam `{"answer":"Não","details":null}`. As duas anamneses permanecem armazenadas mesmo quando o tipo selecionado muda.

Arquivos: PDF, PNG, JPEG, GIF e WebP; máximo 10 MB. SVG não é aceito. O tipo é identificado pela assinatura do conteúdo, não pela extensão. Os bytes ficam em LONGBLOB no banco e são removidos com o anexo, sem arquivos públicos em disco.

O campo url é relativo à API: para imagem/link, prefixe VITE_API_URL; não use a origem do frontend. Em downloads via Axios use responseType=blob. Não defina manualmente Content-Type ao enviar FormData (o navegador precisa incluir o boundary).

## Trabalho no frontend

1. Consultar /user/me após login e chamar /user/logout antes de limpar localStorage.
2. Conectar recuperação/redefinição às rotas reais.
3. Criar QuotationService, AppointmentService e PatientRecordService.
4. Substituir os mocks; carregar novamente os dados após operações.
5. Em drag/drop/resize, persistir por PATCH schedule e reverter a mudança visual se a API falhar.
6. Salvar anamneses e usar multipart para exames.
7. Tratar 401 limpando o estado local e voltando ao login.

Faturamento e configurações continuam sem contrato funcional no guia e não receberam módulos inventados.
