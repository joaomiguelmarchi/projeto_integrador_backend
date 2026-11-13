# Atualização do banco MySQL existente

Não foi executada alteração no banco local do usuário. A suíte automatizada usa banco H2 descartável.

Para uma base existente, faça backup e valide a atualização em uma cópia antes de trocar a aplicação. O Hibernate update já era a estratégia do projeto e foi mantido; não é um sistema de migrações versionadas.

1. Verifique duplicidades de CPF e e-mail antes de criar as novas restrições únicas. Corrija os registros conflitantes sem excluí-los automaticamente.
2. Normalize CPF removendo pontos e hífen; normalize e-mail com trim/lowercase. Corrija CPFs inválidos existentes.
3. Confirme a criação de patient.status_code (default 0), user.status_code e user.session_version (default 0).
4. Confirme índices únicos em patient.document e user.email.
5. Confirme clinic_procedure.value como DECIMAL(12,2). Revise o arredondamento de valores antigos antes da conversão de DOUBLE.
6. Se appointment já existe, execute em uma cópia primeiro: ALTER TABLE appointment MODIFY patient_id INT NULL; o Hibernate update pode não remover NOT NULL de uma coluna existente. As novas colunas incluem end_at, patientName, patientCpf, proceduresJson, professional_user_id, notes e version.
7. Ao iniciar, a aplicação preenche os horários de fim dos atendimentos antigos com início + 1 hora e congela os valores atuais dos procedimentos em proceduresJson. Dados históricos anteriores a essa versão não permitem reconstruir preços antigos que já foram alterados.
8. Verifique as novas tabelas quotations e password_reset_tokens. Itens de orçamentos/atendimentos são JSON em LONGTEXT.
8.1. Prontuário: confirme as tabelas anamnesis (unique em patient_id), anamnesis_response (unique em anamnesis_id, model, question_key) e exam (índice em patient_id), e a coluna patient.city (VARCHAR(100), nullable; pacientes antigos ficam sem cidade até a próxima edição). Os arquivos de exames ficam em disco (`EXAM_STORAGE_DIR`, volume `exam_files` no docker-compose); inclua essa pasta no backup. As tabelas antigas clinical_records e exam_attachments não são mais usadas nem removidas automaticamente.
8.2. Orçamento → agendamento: confirme a coluna appointment.quotation_id (BIGINT, nullable, FK para quotations). Atendimentos existentes ficam sem vínculo.
9. JWTs emitidos antes da versão não possuem sessionVersion e serão invalidados. Os usuários precisam entrar novamente.
10. Verifique login, listagem, inativação/reativação, agendamento sem paciente cadastrado e upload/download de exame após a atualização.

Não use as chaves de src/test/resources nem credenciais de teste em produção.
