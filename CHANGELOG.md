# Changelog

Formato baseado em [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/). O projeto ainda não tem versões
publicadas: as mudanças estão agrupadas pela semana em que entraram na `main`, com o número do pull request.

## [Não lançado]

Mudanças que entrarem na `main` a partir daqui são registradas nesta seção.

### Adicionado

- Conta de admin criada na subida da API, se ainda não existir, a partir de `KIRA_ADMIN_EMAIL`, `KIRA_ADMIN_NOME` e
  `KIRA_ADMIN_SENHA`.
- Rotas do admin em `/api/admin`: indicadores com filtro de período, lista de usuários com busca, filtros e paginação,
  e detalhe da conta com os totais dela, sem senha e com o documento mascarado.
- Admin consulta todos os agendamentos e avaliações, com filtros e paginação, e os dados de cada estúdio (serviços,
  funcionárias, horários e nota média).
- Admin lê a conversa de um agendamento para atender suporte, sem marcar mensagens como lidas e com a consulta
  registrada no log.
- Admin bloqueia, desbloqueia e troca a senha de contas de cliente e de estúdio.
- Tela de teste das rotas de admin em `/painel-admin`, desligada por padrão (`KIRA_ADMIN_PAINEL_TESTE`).
- Guia da API do admin para o front em `docs/api-admin.md`, com exemplos de resposta e os tipos em TypeScript.

### Alterado

- Conta logada sem permissão recebe `403` nas rotas de admin; pela rede, a resposta saía `401`.
- A conta ganhou um número de versão: uma gravação que leu a conta antes de outra (a edição do perfil em andamento
  durante um bloqueio, uma troca de senha ou a exclusão) é recusada com `409` (`DADOS_DESATUALIZADOS`), em vez de
  gravar os dados antigos por cima.

### Testes

- Testes de ponta a ponta da tela de teste do admin com Playwright, na pasta `e2e/`.

## Semana de 23/11 a 29/11/2026

### Adicionado

- Conferência de CPF e CNPJ válidos, de CPF ou CNPJ obrigatório no estúdio e de idade mínima de 18 anos no cadastro e
  na edição de perfil (#99).
- Aviso ao estúdio quando a cliente cancela um atendimento ou exclui a conta; no caso da conta excluída, o aviso não
  leva o nome da cliente (#101).
- Comentário de avaliação com termos ofensivos não é publicado; a lista de termos fica em
  `src/main/resources/moderacao/termos-ofensivos.txt` (#102).
- Revisão manual pelo administrador das verificações de identidade em análise (#96).
- Lembrete do agendamento avisa quando ele ainda aguarda a confirmação do estúdio (#91).
- Autorização por método nos serviços (#92).
- Refresh token guardado como hash (#94).
- Postgres com pgvector e acesso só de leitura para o RAG, por views que leem de funções (#82, #85).

### Alterado

- A cliente cancela ou remarca com pelo menos 24 horas de antecedência; o estúdio continua sem limite (#83).
- Agendamento de serviço desativado é recusado (#84).
- Atendimento que começa à meia-noite conta no dia em que começa, na agenda e no painel (#80).
- Tamanho máximo nos campos de texto (#93), na senha nova (#86), no preço do serviço, até R$ 10.000,00 (#95), e
  conferência dos serviços enviados no cadastro do estúdio (#98).
- Lista de funcionárias só para a empresa dona (#88).
- Imagem base do Java atualizada (#87).

### Testes

- Testes do acesso e dos erros dos controllers (#89), do prazo de 24 horas, do serviço desativado e do RAG (#90) e dos
  tempos de leitura dos clientes HTTP (#81).
- Data dos atendimentos nos testes do serviço de agendamento sempre a pelo menos 3 dias (#100).
- Ajustes na busca de e-mail e nos testes (#97).

## Semana de 16/11 a 22/11/2026

### Adicionado

- Confirmação presencial com código de chegada (Kira Confirm) e o status `CHEGADA_CONFIRMADA` (#71).
- Fotos guardadas em armazenamento compatível com S3, com MinIO no ambiente local (#64).
- Limite de tentativas no login e na recuperação de senha (#57) e limite de pedidos de cadastro por IP (#78).

### Alterado

- Comissão e faturamento usam o valor guardado no agendamento (#62).
- Dois pedidos para o mesmo horário ao mesmo tempo: só um é aceito (#63, #66).
- Provador limitado a 2 prévias por dia (#67).
- MinIO (#69) e kira-ai, como opcional (#70), sobem junto no compose do servidor; kira-ai pelo compose local, na porta
  8001 (#79).
- CI no Java 21 (#75) e actions atualizadas (#73); script de cópia das fotos removido (#68).

### Testes

- Armazenamento das fotos testado com um MinIO de verdade (#77).
- Resultados dos cenários da confirmação presencial (#72) e dos agendamentos simultâneos (#76) registrados.

## Semana de 09/11 a 15/11/2026

### Adicionado

- Exportação dos dados pessoais e exclusão da conta (LGPD) (#58).
- Estúdio vê as avaliações das clientes que atende (#53).
- Valor do serviço guardado no agendamento na hora de agendar (#56).
- Categorias de serviço preferidas da cliente (#59).
- Foto de cada serviço (#60) e de cada funcionária (#61).

### Alterado

- Código de redefinição de senha guardado como resumo (#54).

## Semana de 02/11 a 08/11/2026

### Adicionado

- Chat do agendamento em tempo real (#15), lista de conversas e notificações do navegador (#17).
- Favoritas e contatos de emergência (#27), com edição do contato (#47).
- Busca de estúdios no banco com filtros e paginação (#28).
- Foto de perfil e fotos do portfólio (#30).
- Provador virtual (#31), com limite de prévias por dia (#34) e ordenação dos estúdios pelo portfólio (#41).
- Verificação de identidade com o kira-ai (#38, #55).
- Confirmação do agendamento pelo estúdio (#35) e avisos à cliente quando o estúdio confirma (#40), cancela ou
  remarca (#43).
- Coordenadas calculadas pelo endereço (#37).
- Forma de pagamento registrada ao concluir o atendimento (#29), com correção depois de concluído (#45).
- Lista das avaliações feitas pela cliente (#22) e pelo estúdio (#52).
- Troca de senha da conta logada (#49).
- README do projeto (#33, #44).

### Alterado

- Respostas de erro padronizadas (#19); 403 quando a conta logada não é dona do recurso (#50).
- Só o dono altera o horário do estabelecimento (#16); lista de avaliações da cliente restrita (#23).
- Validade da conexão ao vivo acompanhada pelo servidor (#25); registros simultâneos do mesmo navegador aceitos (#26).
- Painel com atendimentos concluídos (#18).
- Horários que já passaram saem da lista de livres (#39).
- Comissão fora da vitrine de funcionárias (#42).
- CEP normalizado antes de gravar, recusando CEP sem 8 dígitos (#48).

### Testes

- CI rodando os testes nos PRs e na `main` (#24).
- Rotas percorridas com banco de verdade (#20, #21, #32, #36) e `contextLoads` com banco descartável (#51).

## Semana de 26/10 a 01/11/2026

### Adicionado

- Painel da empresa, Swagger e configuração por `.env` (#3), completado com ranking, avaliações e comparação com o
  período anterior (#12).
- Horário de funcionamento da semana (#5) e horário por funcionária no agendamento (#10).
- O que o app precisava do backend, reunido (#7).
- Ver e editar o próprio perfil, cliente e empresa (#13).
- Categoria no serviço e coordenadas do estúdio na vitrine (#14).

### Alterado

- Rota de admin protegida e conta desativada bloqueada (#11).
- Agendamento só com funcionária ativa do próprio estúdio (#8); lista de comissões da funcionária devolvida como DTO
  (#9).
- Permissão de execução do `mvnw` (#4); avisos do Sonar resolvidos (#2) e testes ajustados (#1).
