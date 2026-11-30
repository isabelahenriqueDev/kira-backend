# API do admin: guia para o front

Tudo o que o front precisa para consumir a área de administração: como entrar, cada rota de `/api/admin`, o que
mandar, o que volta e como tratar os erros. Os exemplos de resposta foram copiados da API rodando.

O guia trata só da API. Aparência, layout e organização das telas são do front e não entram aqui.

Este guia serve para uma pessoa ou para uma IA que vá escrever o front. Para uma IA, entregue este arquivo
inteiro e as três fontes abaixo.

## Onde está cada coisa

| O que | Onde |
|---|---|
| Este guia | `docs/api-admin.md` |
| Definição das rotas gerada pela própria API (OpenAPI, em JSON) | `GET http://localhost:8081/v3/api-docs`, com a API no ar. As 13 rotas de admin são os caminhos que começam com `/api/admin` |
| Swagger, a mesma definição para abrir no navegador | `http://localhost:8081/swagger-ui.html` |
| Um cliente pronto que usa todas as rotas (entrada, renovação da sessão, erros, listas, ações) | `src/main/resources/painel-admin/index.html`, a tela de teste do backend. Vale como exemplo das chamadas (o JavaScript); a aparência dela não é referência para o app |
| Formato de entrada e de saída de cada rota, no código | `src/main/java/br/com/kira/kirabackend/controller/Admin*.java` e os records em `dto/response/Admin*.java` |
| Cenários das rotas com o resultado esperado | `docs/cenarios-de-teste.md` (seção "Administração") e `e2e/testes/` |
| Como criar a conta de admin e qual é o login | README, seção "Usuário e senha do admin" |

Se este guia e a API discordarem, vale a API: confira no `/v3/api-docs` e avise para o guia ser corrigido.

## Para rodar o backend enquanto o front é feito

- **Com dados e admin prontos, sem configurar nada:** na pasta `e2e/`, `npm ci` uma vez e `npm run ambiente:subir`.
  A API sobe em `http://127.0.0.1:18081` com o admin `admin.e2e@example.com` / `SenhaAdminE2E123`, num banco
  descartável. `npm run ambiente:derrubar` encerra.
- **No ambiente do dia a dia:** `http://localhost:8081`, com o admin definido no `.env`
  (`KIRA_ADMIN_EMAIL`, `KIRA_ADMIN_NOME`, `KIRA_ADMIN_SENHA`).
- **CORS:** a API só aceita chamadas do navegador vindas dos endereços em `KIRA_CORS_ORIGENS`. Sem a variável,
  valem `http://localhost:8080`, `:3000`, `:5173` e `:4200`. Se o front rodar em outro endereço, acrescente-o.

## Entrar e manter a sessão

Não existe login separado para o admin: é o mesmo `POST /api/auth/login` do app. O que muda é o `tipo` da
resposta.

### `POST /api/auth/login`

```json
{ "email": "admin@exemplo.com", "senha": "a-senha-do-admin" }
```

Resposta `200`:

```json
{
  "token": "<JWT>",
  "refreshToken": "<refresh>",
  "tipo": "ADMIN",
  "nome": "Admin E2E",
  "email": "admin.e2e@example.com",
  "id": "a4ca9e80-08fc-4c88-83fc-e092b86eebcb"
}
```

- `tipo` é `ADMIN`, `EMPRESA` ou `CLIENTE`. **Só uma sessão com `tipo` `ADMIN` serve para as rotas de admin.** Se
  entrar uma conta de outro tipo, encerre a sessão criada (`POST /api/auth/logout`) e não siga adiante. A API
  recusa de qualquer forma: essa conta recebe `403` em todas as rotas de admin.
- `401` com `"erro": "CREDENCIAIS_INVALIDAS"`: e-mail ou senha errados (a mensagem é a mesma para conta que não
  existe, senha errada e conta bloqueada).
- `429` com `"erro": "TENTATIVAS_EXCEDIDAS"` e o cabeçalho `Retry-After` (segundos): muitas senhas erradas.
  A `mensagem` já diz quanto esperar.

### Em todo pedido para `/api/admin`

```
Authorization: Bearer <token>
Content-Type: application/json
```

O `token` vale 1 hora. O `refreshToken` vale mais (7 dias no `.env.example`) e serve para pegar outro par.

### `POST /api/auth/refresh`

```json
{ "refreshToken": "<refresh>" }
```

Resposta `200`: o mesmo formato do login, com `token` e `refreshToken` novos. O refresh antigo deixa de valer:
guarde sempre o par mais recente. `400` com `"erro": "REGRA_DE_NEGOCIO"` quando o refresh é inválido, venceu ou
a conta foi bloqueada: a sessão acabou e é preciso entrar de novo.

### `POST /api/auth/logout`

```json
{ "refreshToken": "<refresh>" }
```

Resposta `204`. Chame ao encerrar a sessão e apague os dois tokens guardados.

### O que fazer com cada resposta de sessão

| Resposta de uma rota de admin | Significa | Como tratar |
|---|---|---|
| `401`, sem corpo | Sem token, token vencido, ou a sessão foi encerrada | Renovar uma vez com o `refreshToken` e repetir o pedido. Se a renovação falhar, a sessão acabou: entrar de novo |
| `403`, sem corpo | Está logado, mas a conta não é de admin | Não adianta renovar nem repetir: a conta não tem permissão |

Com vários pedidos ao mesmo tempo, faça uma renovação só e deixe os outros esperarem por ela: cada renovação
invalida o refresh anterior.

## O que vale para todas as rotas

### Erros

Todo erro com corpo tem este formato:

```json
{
  "timestamp": "2026-11-30T00:17:19.783994256",
  "status": 400,
  "erro": "REGRA_DE_NEGOCIO",
  "mensagem": "A data de fim deve ser igual ou posterior à data de início",
  "path": "/api/admin/indicadores",
  "erros": null
}
```

A `mensagem` está em português e foi escrita para quem usa o sistema. O `erro` é o código para o código do front
decidir o que fazer:

| Status | `erro` | Quando | Como tratar |
|---|---|---|---|
| 400 | `REGRA_DE_NEGOCIO` | A regra recusou: período invertido, página ou tamanho fora do limite, conta já bloqueada, alvo é admin ou conta excluída | A `mensagem` diz o motivo. Repetir igual não resolve |
| 400 | `REQUISICAO_INVALIDA` | Um valor não tem o formato esperado: status que não existe, data mal formatada, id que não é UUID | É erro de quem chamou: corrigir o que foi enviado |
| 400 | `VALIDACAO` | Um campo do corpo não passou na validação | `erros` traz a mensagem de cada campo, pelo nome do campo |
| 401 | sem corpo | Sessão ausente ou vencida | Renovar e repetir (ver acima) |
| 403 | sem corpo | Conta que não é admin | Não repetir: a conta não tem permissão |
| 404 | `RECURSO_NAO_ENCONTRADO` | A conta, o estúdio, o agendamento ou a verificação não existe | A `mensagem` diz o que não foi encontrado |
| 409 | `DADOS_DESATUALIZADOS` | Outra operação mexeu nos mesmos dados ao mesmo tempo; nada foi gravado | Buscar os dados de novo e só então repetir |
| 429 | `TENTATIVAS_EXCEDIDAS` | Limite de tentativas (login) | Esperar: `Retry-After` diz os segundos |
| 500 | `ERRO_INTERNO` | Erro no servidor | Pode repetir mais tarde; a `mensagem` é genérica de propósito |

Exemplo de `VALIDACAO` (senha nova curta):

```json
{
  "timestamp": "2026-11-30T00:17:19.802290067",
  "status": 400,
  "erro": "VALIDACAO",
  "mensagem": "Erro de validação nos campos informados",
  "path": "/api/admin/usuarios/2019ce1b-93d2-4e95-ba27-954ebd3ad807/senha",
  "erros": { "novaSenha": "Senha deve ter no mínimo 8 caracteres" }
}
```

### Listas com página

As três listas (`/usuarios`, `/agendamentos`, `/avaliacoes`) aceitam `pagina` (começa em `0`, padrão `0`) e
`tamanho` (de `1` a `100`, padrão `20`) e respondem sempre neste envelope:

```json
{ "itens": [], "pagina": 0, "tamanho": 20, "totalItens": 0, "totalPaginas": 0 }
```

- Página além da última volta com `itens` vazio e os totais certos.
- A ordem é estável entre as páginas: nenhuma linha se repete nem some ao avançar.
- Ao mudar um filtro, volte para `pagina=0`.
- Filtro em branco (`?status=`) vale como não informado.

### Datas, números e textos

- **Data com hora:** `"2026-11-29T23:44:06.414007"`, no horário de Brasília, **sem fuso** e com fração de segundo
  variável. Não passe direto para `new Date(...)` esperando UTC: trate como horário local de Brasília.
- **Só data** (filtros de período): `2026-11-29`. O dia de `dataFim` entra inteiro.
- **Hora** (horários do estúdio): `"07:00:00"`.
- **Dinheiro** (`valor`, `preco`): número em reais, sem formatação (`80.0`).
- **`notaMedia`:** número sem arredondar (pode vir `3.6666666666666665`) ou `null` quando não há avaliações.
- **Ids:** UUID em texto.
- **Texto escrito por usuárias** (nome, comentário da avaliação, mensagem do chat, nome de serviço): é texto
  puro e pode conter `<`, `>` e aspas. Por segurança, nunca o interprete como HTML.
- **Campos que podem vir `null`** estão marcados com `| null` nos tipos do fim deste guia.

### Valores possíveis

| Campo | Valores |
|---|---|
| `tipo` (da conta) | `CLIENTE`, `EMPRESA`, `ADMIN` |
| `situacao` | `ATIVA`, `BLOQUEADA`, `EXCLUIDA` |
| `verificacao` | `VERIFIED`, `IN_REVIEW`, `REJECTED`, `PENDING` ou `null` (nunca enviou) |
| filtro `verificacao` | os quatro acima e `SEM_VERIFICACAO` |
| `status` (do agendamento) | `PENDENTE`, `CONFIRMADO`, `CHEGADA_CONFIRMADA`, `CANCELADO`, `CONCLUIDO`, `REAGENDADO` |
| `formaPagamento` | `DINHEIRO`, `CARTAO_CREDITO`, `CARTAO_DEBITO`, `PIX` ou `null` |
| `tipoAvaliador` | `CLIENTE` (a cliente avaliou o estúdio), `EMPRESA` (o estúdio avaliou a cliente) |
| `tipoEstabelecimento` | `ESTABELECIMENTO`, `AUTONOMA` |
| `categoria` (do serviço) | `CILIOS`, `SOBRANCELHAS`, `MAQUIAGEM`, `BARBA`, `UNHAS`, `MASSAGEM`, `ESTETICA`, `CABELO`, `OUTRO` |
| `diaSemana` | `DOMINGO`, `SEGUNDA`, `TERCA`, `QUARTA`, `QUINTA`, `SEXTA`, `SABADO` |
| `tipoDocumento` (da verificação) | `CNH`, `RG` |

`situacao` separa o que `ativo` não separa: a conta `BLOQUEADA` e a `EXCLUIDA` têm as duas `"ativo": false`. A
excluída foi anonimizada a pedido da própria pessoa (aparece com o nome "Conta excluída") e não aceita
nenhuma ação.

## Rotas

Todas exigem o token de um admin. Resumo:

| Método e caminho | Para quê |
|---|---|
| `GET /api/admin/indicadores` | Números gerais |
| `GET /api/admin/usuarios` | Lista de contas |
| `GET /api/admin/usuarios/{id}` | Detalhe de uma conta |
| `GET /api/admin/estudios/{id}` | Dados próprios de um estúdio |
| `PATCH /api/admin/usuarios/{id}/bloquear` | Bloquear a conta |
| `PATCH /api/admin/usuarios/{id}/desbloquear` | Desbloquear a conta |
| `PATCH /api/admin/usuarios/{id}/senha` | Trocar a senha da conta |
| `GET /api/admin/agendamentos` | Lista de agendamentos |
| `GET /api/admin/agendamentos/{id}/mensagens` | Conversa de um agendamento |
| `GET /api/admin/avaliacoes` | Lista de avaliações |
| `GET /api/admin/verificacoes/em-analise` | Fila de verificações de identidade |
| `POST /api/admin/verificacoes/{id}/aprovar` | Aprovar uma verificação |
| `POST /api/admin/verificacoes/{id}/reprovar` | Reprovar uma verificação |

### `GET /api/admin/indicadores`

| Parâmetro | Tipo | Obrigatório | O que faz |
|---|---|---|---|
| `dataInicio` | data | não | Conta só o que foi criado a partir deste dia |
| `dataFim` | data | não | Conta só o que foi criado até este dia, inclusive |

Sem datas, conta tudo. Com uma só, o outro lado fica aberto. O período vale pela **data de criação** de cada
coisa. `400` se o fim vem antes do início.

```json
{
  "dataInicio": null,
  "dataFim": null,
  "usuarios": { "clientes": 3, "estudios": 2 },
  "agendamentosPorStatus": {
    "PENDENTE": 1, "CONFIRMADO": 1, "CHEGADA_CONFIRMADA": 0,
    "CANCELADO": 1, "CONCLUIDO": 2, "REAGENDADO": 0
  },
  "totalAgendamentos": 5,
  "avaliacoes": 3,
  "verificacoesEmAnalise": 1
}
```

- `usuarios` não conta admins nem contas excluídas; conta as bloqueadas.
- `agendamentosPorStatus` traz sempre os seis status, com `0` nos que não têm nenhum.

### `GET /api/admin/usuarios`

| Parâmetro | Tipo | Obrigatório | O que faz |
|---|---|---|---|
| `busca` | texto, até 150 | não | Trecho do nome ou do e-mail, sem diferenciar maiúscula nem acento |
| `tipo` | `CLIENTE`, `EMPRESA`, `ADMIN` | não | Só contas desse tipo |
| `ativo` | `true`, `false` | não | `false` traz bloqueadas e excluídas |
| `verificacao` | ver "Valores possíveis" | não | Pela situação da verificação de identidade |
| `pagina`, `tamanho` | número | não | Ver "Listas com página" |

Ordem: conta mais nova primeiro.

```json
{
  "itens": [
    {
      "id": "523c4cf0-d338-48df-a33f-1e66d9252a16",
      "nome": "Carla Mendes",
      "email": "carla@exemplo.com",
      "tipo": "CLIENTE",
      "ativo": true,
      "situacao": "ATIVA",
      "verificacao": "IN_REVIEW",
      "dataCriacao": "2026-11-29T23:44:06.143904"
    }
  ],
  "pagina": 0,
  "tamanho": 20,
  "totalItens": 6,
  "totalPaginas": 1
}
```

### `GET /api/admin/usuarios/{id}`

`404` se a conta não existe.

```json
{
  "id": "826c7a45-06c7-43f1-ac75-6f9c58b80b51",
  "nome": "Estúdio Bela",
  "email": "bela@exemplo.com",
  "telefone": "62999990001",
  "tipo": "EMPRESA",
  "tipoEstabelecimento": "ESTABELECIMENTO",
  "ativo": true,
  "situacao": "ATIVA",
  "documento": "**.930.892/0001-**",
  "cidade": "Goiânia",
  "estado": "GO",
  "verificacao": null,
  "dataCriacao": "2026-11-29T23:44:06.414007",
  "totais": { "agendamentos": 3, "avaliacoesFeitas": 1, "avaliacoesRecebidas": 2 }
}
```

- `documento` vem **sempre mascarado** (CPF `***.410.240-**`, CNPJ `**.930.892/0001-**`). O documento completo
  não existe em nenhuma resposta: não há o que "revelar".
- `tipoEstabelecimento` só vem para estúdio; nos outros é `null`.
- `documento`, `telefone`, `cidade`, `estado` e `verificacao` podem vir `null` (sempre, na conta de admin e na
  conta excluída).
- Para uma conta de estúdio (`"tipo": "EMPRESA"`), busque também `GET /api/admin/estudios/{id}` com o mesmo id.

### `GET /api/admin/estudios/{id}`

O `id` é o da conta do estúdio. `404` se a conta não existe ou não é um estúdio.

```json
{
  "id": "826c7a45-06c7-43f1-ac75-6f9c58b80b51",
  "nome": "Estúdio Bela",
  "tipoEstabelecimento": "ESTABELECIMENTO",
  "descricao": "Atendimento com hora marcada",
  "especialidades": null,
  "cidade": "Goiânia",
  "estado": "GO",
  "notaMedia": 3.5,
  "totalAvaliacoes": 2,
  "fotosPortfolio": 0,
  "servicos": [
    { "id": "256bcca8-3d8c-40c0-a68b-4df82f5877d2", "nome": "Corte feminino", "categoria": "CABELO", "preco": 80.0, "duracaoMinutos": 60, "ativo": true }
  ],
  "funcionarias": [
    { "id": "…", "nome": "Bia", "ativo": true }
  ],
  "horarios": [
    { "diaSemana": "DOMINGO", "horaInicio": "07:00:00", "horaFim": "22:00:00" }
  ]
}
```

- `notaMedia` e `totalAvaliacoes` contam só as avaliações feitas por clientes, como na vitrine.
- `servicos` e `funcionarias` trazem ativos e inativos, em ordem de nome; podem vir vazios.
- `horarios` vem na ordem da semana começando no domingo, só com os dias em que o estúdio abre.

### `PATCH /api/admin/usuarios/{id}/bloquear`

Sem corpo. Resposta `204`, sem corpo.

- Efeito: a conta deixa de entrar, as sessões abertas caem na hora e o chat aberto é fechado. Os agendamentos
  dela não são cancelados. Estúdio bloqueado sai da vitrine.
- `400` quando a conta é de administrador ("Não é possível bloquear uma conta de administrador"), foi excluída
  ("Conta excluída não pode ser bloqueada") ou já está bloqueada ("Esta conta já está bloqueada").
- `404` se a conta não existe.

### `PATCH /api/admin/usuarios/{id}/desbloquear`

Sem corpo. Resposta `204`. A conta volta a entrar com a senha que já tinha.

- `400` quando a conta é de administrador, foi excluída ("Conta excluída não pode ser reativada") ou não está
  bloqueada ("Esta conta não está bloqueada").
- `404` se a conta não existe.

### `PATCH /api/admin/usuarios/{id}/senha`

```json
{ "novaSenha": "DefinidaPeloAdmin77" }
```

Resposta `204`. A senha precisa de 8 caracteres ou mais (até 72 bytes).

- Efeito: a senha antiga para de valer e todas as sessões da conta caem.
- `400` com `"erro": "VALIDACAO"` e `erros.novaSenha` quando a senha é inválida.
- `400` com `"erro": "REGRA_DE_NEGOCIO"` quando a conta é de administrador ou foi excluída. O admin troca a
  própria senha em `PATCH /api/auth/senha`, com `{ "senhaAtual", "novaSenha" }`.
- `404` se a conta não existe.

Depois de qualquer uma das três ações, busque de novo o detalhe e a lista: a resposta não traz a conta.
O que a API aceita para cada conta (o que está como "recusa" responde `400`):

| `tipo` e `situacao` | Bloquear | Desbloquear | Trocar senha |
|---|---|---|---|
| `CLIENTE` ou `EMPRESA`, `ATIVA` | aceita | recusa | aceita |
| `CLIENTE` ou `EMPRESA`, `BLOQUEADA` | recusa | aceita | aceita |
| qualquer tipo, `EXCLUIDA` | recusa | recusa | recusa |
| `ADMIN` | recusa | recusa | recusa |

### `GET /api/admin/agendamentos`

| Parâmetro | Tipo | Obrigatório | O que faz |
|---|---|---|---|
| `status` | ver "Valores possíveis" | não | Só agendamentos nesse status |
| `dataInicio`, `dataFim` | data | não | Pelo **dia do atendimento** (não pela data de criação) |
| `usuarioId` | UUID | não | Agendamentos em que a conta é a cliente ou o estúdio |
| `pagina`, `tamanho` | número | não | Ver "Listas com página" |

Ordem: atendimento mais recente primeiro.

```json
{
  "itens": [
    {
      "id": "6f32fce3-19f7-4b9e-b3e8-701231bff5a5",
      "status": "CONCLUIDO",
      "dataHoraInicio": "2026-12-03T10:00:00",
      "dataHoraFim": "2026-12-03T11:00:00",
      "valor": 80.0,
      "formaPagamento": "PIX",
      "cliente": { "id": "2019ce1b-93d2-4e95-ba27-954ebd3ad807", "nome": "Ana Souza" },
      "estudio": { "id": "826c7a45-06c7-43f1-ac75-6f9c58b80b51", "nome": "Estúdio Bela" },
      "servico": "Corte feminino",
      "funcionaria": null,
      "dataCriacao": "2026-11-29T23:44:06.931751"
    }
  ],
  "pagina": 0,
  "tamanho": 20,
  "totalItens": 1,
  "totalPaginas": 1
}
```

- `funcionaria` (nome) e `formaPagamento` podem vir `null`.
- As observações que a cliente escreveu no agendamento não aparecem para o admin.
- Para "os agendamentos desta conta", use `usuarioId` com o id do detalhe.

### `GET /api/admin/agendamentos/{id}/mensagens`

A conversa inteira do agendamento, da mensagem mais antiga para a mais nova. Lista vazia quando não houve
conversa. `404` se o agendamento não existe.

```json
[
  {
    "id": "d1c92c6b-94ad-459d-972b-4f7e7728989b",
    "agendamentoId": "6f32fce3-19f7-4b9e-b3e8-701231bff5a5",
    "remetenteId": "2019ce1b-93d2-4e95-ba27-954ebd3ad807",
    "nomeRemetente": "Ana Souza",
    "conteudo": "Oi! Posso chegar 10 minutos antes?",
    "lida": false,
    "dataEnvio": "2026-11-29T23:44:06.960606"
  }
]
```

- Para saber se quem enviou foi a cliente ou o estúdio, compare `remetenteId` com `cliente.id` e `estudio.id`
  da linha do agendamento.
- É só leitura: abrir a conversa não marca nada como lido nem avisa ninguém. Não há rota para o admin enviar
  mensagem.
- Cada chamada fica registrada no log do servidor com o id do admin. Chame esta rota só quando o admin pedir
  para abrir aquela conversa, e não em lote para todos os agendamentos de uma lista.

### `GET /api/admin/avaliacoes`

| Parâmetro | Tipo | Obrigatório | O que faz |
|---|---|---|---|
| `tipoAvaliador` | `CLIENTE`, `EMPRESA` | não | Quem escreveu a avaliação |
| `nota` | `1` a `5` | não | Nota exata |
| `dataInicio`, `dataFim` | data | não | Pela data de criação da avaliação |
| `usuarioId` | UUID | não | Avaliações em que a conta é a cliente ou o estúdio |
| `pagina`, `tamanho` | número | não | Ver "Listas com página" |

Ordem: avaliação mais nova primeiro.

```json
{
  "itens": [
    {
      "id": "a30531da-5ebf-4057-9d22-7a93198460c9",
      "nota": 5,
      "comentario": "Atendimento ótimo",
      "tipoAvaliador": "CLIENTE",
      "cliente": { "id": "2019ce1b-93d2-4e95-ba27-954ebd3ad807", "nome": "Ana Souza" },
      "estudio": { "id": "826c7a45-06c7-43f1-ac75-6f9c58b80b51", "nome": "Estúdio Bela" },
      "agendamentoId": "6f32fce3-19f7-4b9e-b3e8-701231bff5a5",
      "dataCriacao": "2026-11-29T23:44:07.050154"
    }
  ],
  "pagina": 0,
  "tamanho": 20,
  "totalItens": 1,
  "totalPaginas": 1
}
```

`comentario` pode vir `null`. Não há rota para o admin apagar ou editar uma avaliação.

### `GET /api/admin/verificacoes/em-analise`

A fila das verificações de identidade que o serviço deixou para revisão manual, da mais antiga para a mais nova.
Sem parâmetros e sem página.

```json
[
  {
    "id": "a10393df-df91-4acb-8873-7b10f73f8409",
    "usuarioId": "523c4cf0-d338-48df-a33f-1e66d9252a16",
    "nome": "Carla Mendes",
    "tipoUsuario": "CLIENTE",
    "tipoDocumento": "CNH",
    "motivos": ["LOW_FACE_SIMILARITY"],
    "similaridade": 0.61,
    "confiancaOcr": 0.9,
    "requestId": "req-exemplo-1",
    "dataCriacao": "2026-11-29T23:44:07.325368"
  }
]
```

As fotos e os dados lidos do documento não são guardados: só o resultado do serviço. `similaridade` e
`confiancaOcr` podem vir `null`.

### `POST /api/admin/verificacoes/{id}/aprovar` e `/reprovar`

Sem corpo. Resposta `204`. Aprovar deixa a conta verificada; reprovar conta como uma tentativa usada.

- `400` ("Esta verificação não está em análise") se alguém já decidiu.
- `404` se a verificação não existe.

Depois, busque a fila de novo.

## Do que o admin precisa para a rota

| O admin quer | Rotas |
|---|---|
| Entrar | `POST /api/auth/login`; se `tipo` não for `ADMIN`, `POST /api/auth/logout` |
| Sair | `POST /api/auth/logout` |
| Ver os números gerais | `GET /api/admin/indicadores` |
| Achar contas (clientes, estúdios) | `GET /api/admin/usuarios` com `tipo`, `busca`, `ativo`, `verificacao` |
| Ver uma conta | `GET /api/admin/usuarios/{id}`; se for estúdio, também `GET /api/admin/estudios/{id}` |
| Bloquear, desbloquear, trocar senha | os três `PATCH` de `/api/admin/usuarios/{id}`; depois, o detalhe de novo |
| Ver os agendamentos de uma conta | `GET /api/admin/agendamentos?usuarioId={id}` |
| Ver as avaliações de uma conta | `GET /api/admin/avaliacoes?usuarioId={id}` |
| Ver todos os agendamentos | `GET /api/admin/agendamentos` com `status` e período |
| Ler a conversa de um agendamento | `GET /api/admin/agendamentos/{id}/mensagens` |
| Ver todas as avaliações | `GET /api/admin/avaliacoes` com `nota`, `tipoAvaliador` e período |
| Revisar verificações em análise | `GET /api/admin/verificacoes/em-analise`; `POST .../aprovar` ou `.../reprovar` |

## O que ainda não existe

Não invente rota para isto: o backend não tem.

- **Denúncias e suspensão de perfil:** estão em outro PR (canal de segurança) e ainda não entraram.
- **Receita, comissão e transações:** dependem do pagamento, que ficou para depois.
- **Criar, editar ou excluir contas pelo admin**, e **criar outro admin** pela API: a conta de admin nasce só na
  subida da API, pelas variáveis do `.env`.
- **Apagar ou editar avaliações, cancelar agendamentos e enviar mensagens** como admin.
- **Busca de texto dentro das conversas.**

## Tipos (TypeScript)

Prontos para copiar. Os nomes dos campos são exatamente os da API.

```ts
export type TipoConta = 'CLIENTE' | 'EMPRESA' | 'ADMIN';
export type SituacaoConta = 'ATIVA' | 'BLOQUEADA' | 'EXCLUIDA';
export type StatusVerificacao = 'VERIFIED' | 'IN_REVIEW' | 'REJECTED' | 'PENDING';
export type FiltroVerificacao = StatusVerificacao | 'SEM_VERIFICACAO';
export type StatusAgendamento =
  | 'PENDENTE' | 'CONFIRMADO' | 'CHEGADA_CONFIRMADA' | 'CANCELADO' | 'CONCLUIDO' | 'REAGENDADO';
export type FormaPagamento = 'DINHEIRO' | 'CARTAO_CREDITO' | 'CARTAO_DEBITO' | 'PIX';
export type TipoAvaliador = 'CLIENTE' | 'EMPRESA';
export type TipoEstabelecimento = 'ESTABELECIMENTO' | 'AUTONOMA';
export type CategoriaServico =
  | 'CILIOS' | 'SOBRANCELHAS' | 'MAQUIAGEM' | 'BARBA' | 'UNHAS' | 'MASSAGEM' | 'ESTETICA' | 'CABELO' | 'OUTRO';
export type DiaSemana = 'DOMINGO' | 'SEGUNDA' | 'TERCA' | 'QUARTA' | 'QUINTA' | 'SEXTA' | 'SABADO';

/** Data com hora de Brasília, sem fuso: "2026-11-29T23:44:06.414007". */
export type DataHora = string;
/** Só a data: "2026-11-29". */
export type Data = string;

export interface Sessao {
  token: string;
  refreshToken: string;
  tipo: TipoConta;
  nome: string;
  email: string;
  id: string;
}

export interface ErroDaApi {
  timestamp: DataHora;
  status: number;
  erro: string;
  mensagem: string;
  path: string;
  /** Só no erro VALIDACAO: a mensagem de cada campo. */
  erros: Record<string, string> | null;
}

export interface Pagina<T> {
  itens: T[];
  pagina: number;
  tamanho: number;
  totalItens: number;
  totalPaginas: number;
}

export interface Indicadores {
  dataInicio: Data | null;
  dataFim: Data | null;
  usuarios: { clientes: number; estudios: number };
  agendamentosPorStatus: Record<StatusAgendamento, number>;
  totalAgendamentos: number;
  avaliacoes: number;
  verificacoesEmAnalise: number;
}

export interface ContaResumo {
  id: string;
  nome: string;
  email: string;
  tipo: TipoConta;
  ativo: boolean;
  situacao: SituacaoConta;
  verificacao: StatusVerificacao | null;
  dataCriacao: DataHora;
}

export interface ContaDetalhe {
  id: string;
  nome: string;
  email: string;
  telefone: string | null;
  tipo: TipoConta;
  tipoEstabelecimento: TipoEstabelecimento | null;
  ativo: boolean;
  situacao: SituacaoConta;
  /** Sempre mascarado. */
  documento: string | null;
  cidade: string | null;
  estado: string | null;
  verificacao: StatusVerificacao | null;
  dataCriacao: DataHora;
  totais: { agendamentos: number; avaliacoesFeitas: number; avaliacoesRecebidas: number };
}

export interface Estudio {
  id: string;
  nome: string;
  tipoEstabelecimento: TipoEstabelecimento;
  descricao: string | null;
  especialidades: string | null;
  cidade: string | null;
  estado: string | null;
  notaMedia: number | null;
  totalAvaliacoes: number;
  fotosPortfolio: number;
  servicos: {
    id: string; nome: string; categoria: CategoriaServico; preco: number; duracaoMinutos: number; ativo: boolean;
  }[];
  funcionarias: { id: string; nome: string; ativo: boolean }[];
  /** horaInicio e horaFim no formato "07:00:00". */
  horarios: { diaSemana: DiaSemana; horaInicio: string; horaFim: string }[];
}

export interface ContaRef {
  id: string;
  nome: string;
}

export interface Agendamento {
  id: string;
  status: StatusAgendamento;
  dataHoraInicio: DataHora;
  dataHoraFim: DataHora;
  valor: number;
  formaPagamento: FormaPagamento | null;
  cliente: ContaRef;
  estudio: ContaRef;
  /** Nome do serviço. */
  servico: string;
  /** Nome da funcionária. */
  funcionaria: string | null;
  dataCriacao: DataHora;
}

export interface Mensagem {
  id: string;
  agendamentoId: string;
  remetenteId: string;
  nomeRemetente: string;
  conteudo: string;
  lida: boolean;
  dataEnvio: DataHora;
}

export interface Avaliacao {
  id: string;
  nota: number;
  comentario: string | null;
  tipoAvaliador: TipoAvaliador;
  cliente: ContaRef;
  estudio: ContaRef;
  agendamentoId: string;
  dataCriacao: DataHora;
}

export interface VerificacaoEmAnalise {
  id: string;
  usuarioId: string;
  nome: string;
  tipoUsuario: TipoConta;
  tipoDocumento: 'CNH' | 'RG';
  motivos: string[];
  similaridade: number | null;
  confiancaOcr: number | null;
  requestId: string | null;
  dataCriacao: DataHora;
}
```
