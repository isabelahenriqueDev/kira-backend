package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.entity.Agendamento;
import br.com.kira.kirabackend.domain.entity.Cliente;
import br.com.kira.kirabackend.domain.entity.Empresa;
import br.com.kira.kirabackend.domain.entity.Mensagem;
import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.domain.enums.FormaPagamento;
import br.com.kira.kirabackend.domain.enums.StatusAgendamento;
import br.com.kira.kirabackend.dto.response.AdminAgendamentoResponse;
import br.com.kira.kirabackend.dto.response.AdminContaRefResponse;
import br.com.kira.kirabackend.dto.response.MensagemResponse;
import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.exception.RecursoNaoEncontradoException;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.repository.AdminAgendamentoRepository;
import br.com.kira.kirabackend.repository.AdminAgendamentoRepository.Filtro;
import br.com.kira.kirabackend.repository.AdminAgendamentoRepository.Linha;
import br.com.kira.kirabackend.repository.AgendamentoRepository;
import br.com.kira.kirabackend.repository.MensagemRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@DisplayName("Agendamentos vistos pelo admin")
class AdminAgendamentoServiceTest {

    private static final Filtro SEM_FILTRO = new Filtro(null, null, null, null);

    @Mock
    private AdminAgendamentoRepository repository;

    @Mock
    private AgendamentoRepository agendamentoRepository;

    @Mock
    private MensagemRepository mensagemRepository;

    @InjectMocks
    private AdminAgendamentoService service;

    private static Linha linha(String funcionaria, FormaPagamento formaPagamento) {
        return new Linha(
                UUID.randomUUID(), StatusAgendamento.CONCLUIDO,
                LocalDateTime.of(2026, 11, 28, 14, 0), LocalDateTime.of(2026, 11, 28, 15, 0),
                new BigDecimal("80.00"), formaPagamento,
                UUID.randomUUID(), "Ana Souza", UUID.randomUUID(), "Estúdio Bela",
                "Corte feminino", funcionaria, LocalDateTime.of(2026, 11, 20, 10, 0));
    }

    @Nested
    @DisplayName("Lista")
    class Lista {

        @Test
        @DisplayName("Sem filtros: conta e busca a página com o filtro vazio, e mais nada")
        void semFiltros() {
            when(repository.contar(SEM_FILTRO)).thenReturn(1L);
            when(repository.buscar(SEM_FILTRO, 0, 20)).thenReturn(List.of(linha("Bia", FormaPagamento.PIX)));

            PaginaResponse<AdminAgendamentoResponse> pagina = service.listar(null, null, null, null, 0, 20);

            assertEquals(1, pagina.itens().size());
            verify(repository).contar(SEM_FILTRO);
            verify(repository).buscar(SEM_FILTRO, 0, 20);
            // Duas consultas no total: nada é buscado por linha
            verifyNoMoreInteractions(repository);
            verifyNoInteractions(agendamentoRepository, mensagemRepository);
        }

        @Test
        @DisplayName("Com filtros: o período vira [início 00:00, dia seguinte ao fim 00:00) e o resto passa igual")
        void comFiltros() {
            UUID usuarioId = UUID.randomUUID();
            Filtro esperado = new Filtro(StatusAgendamento.CANCELADO,
                    LocalDateTime.of(2026, 11, 1, 0, 0), LocalDateTime.of(2026, 12, 1, 0, 0), usuarioId);
            when(repository.contar(esperado)).thenReturn(45L);
            when(repository.buscar(esperado, 2, 10)).thenReturn(List.of());

            PaginaResponse<AdminAgendamentoResponse> pagina = service.listar(StatusAgendamento.CANCELADO,
                    LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), usuarioId, 2, 10);

            verify(repository).buscar(esperado, 2, 10);
            assertEquals(2, pagina.pagina());
            assertEquals(10, pagina.tamanho());
            assertEquals(45, pagina.totalItens());
            assertEquals(5, pagina.totalPaginas());
        }

        @Test
        @DisplayName("Monta cada item com os dados da linha, e a cliente e o estúdio como referência (id e nome)")
        void montaOItem() {
            Linha linha = linha("Bia", FormaPagamento.PIX);
            when(repository.contar(SEM_FILTRO)).thenReturn(1L);
            when(repository.buscar(SEM_FILTRO, 0, 20)).thenReturn(List.of(linha));

            AdminAgendamentoResponse item = service.listar(null, null, null, null, 0, 20).itens().get(0);

            assertEquals(new AdminAgendamentoResponse(
                    linha.id(), StatusAgendamento.CONCLUIDO,
                    LocalDateTime.of(2026, 11, 28, 14, 0), LocalDateTime.of(2026, 11, 28, 15, 0),
                    new BigDecimal("80.00"), FormaPagamento.PIX,
                    new AdminContaRefResponse(linha.clienteId(), "Ana Souza"),
                    new AdminContaRefResponse(linha.estudioId(), "Estúdio Bela"),
                    "Corte feminino", "Bia", LocalDateTime.of(2026, 11, 20, 10, 0)), item);
        }

        @Test
        @DisplayName("Sem funcionária e sem forma de pagamento: os dois campos vêm nulos")
        void camposOpcionaisNulos() {
            when(repository.contar(SEM_FILTRO)).thenReturn(1L);
            when(repository.buscar(SEM_FILTRO, 0, 20)).thenReturn(List.of(linha(null, null)));

            AdminAgendamentoResponse item = service.listar(null, null, null, null, 0, 20).itens().get(0);

            assertNull(item.funcionaria());
            assertNull(item.formaPagamento());
        }

        @Test
        @DisplayName("A ordem dos itens é a que veio do banco")
        void mantemAOrdem() {
            Linha primeira = linha("Bia", FormaPagamento.PIX);
            Linha segunda = linha(null, null);
            when(repository.contar(SEM_FILTRO)).thenReturn(2L);
            when(repository.buscar(SEM_FILTRO, 0, 20)).thenReturn(List.of(primeira, segunda));

            List<AdminAgendamentoResponse> itens = service.listar(null, null, null, null, 0, 20).itens();

            assertEquals(List.of(primeira.id(), segunda.id()),
                    itens.stream().map(AdminAgendamentoResponse::id).toList());
        }

        @Test
        @DisplayName("Sem resultado: não busca a página e devolve zero páginas")
        void semResultado() {
            when(repository.contar(SEM_FILTRO)).thenReturn(0L);

            PaginaResponse<AdminAgendamentoResponse> pagina = service.listar(null, null, null, null, 0, 20);

            assertEquals(new PaginaResponse<>(List.of(), 0, 20, 0, 0), pagina);
            verify(repository, never()).buscar(any(), anyInt(), anyInt());
        }

        @Test
        @DisplayName("Página além do fim: lista vazia com os totais de verdade, sem a segunda consulta")
        void paginaAlemDoFim() {
            when(repository.contar(SEM_FILTRO)).thenReturn(8L);

            PaginaResponse<AdminAgendamentoResponse> pagina = service.listar(null, null, null, null, 3, 3);

            assertEquals(new PaginaResponse<>(List.of(), 3, 3, 8, 3), pagina);
            verify(repository, never()).buscar(any(), anyInt(), anyInt());
        }

        @ParameterizedTest
        @CsvSource({"-1, 20", "0, 0", "0, 101"})
        @DisplayName("Página negativa ou tamanho fora de 1 a 100: recusado antes de consultar o banco")
        void paginaInvalida(int pagina, int tamanho) {
            assertThrows(RegraDeNegocioException.class, () -> service.listar(null, null, null, null, pagina, tamanho));

            verifyNoInteractions(repository);
        }

        @Test
        @DisplayName("Fim antes do início: recusado antes de consultar o banco, com a mensagem do painel da empresa")
        void periodoInvertido() {
            LocalDate inicio = LocalDate.of(2026, 11, 30);
            LocalDate fim = LocalDate.of(2026, 11, 1);

            RegraDeNegocioException erro = assertThrows(RegraDeNegocioException.class,
                    () -> service.listar(null, inicio, fim, null, 0, 20));

            assertEquals("A data de fim deve ser igual ou posterior à data de início", erro.getMessage());
            verifyNoInteractions(repository);
        }
    }

    @Nested
    @DisplayName("Conversa de um agendamento")
    class Conversa {

        private static final String TEXTO = "Posso levar minha filha?";

        private final UUID agendamentoId = UUID.randomUUID();
        private final UUID adminId = UUID.randomUUID();

        private Agendamento agendamento() {
            Agendamento agendamento = new Agendamento();
            agendamento.setId(agendamentoId);
            return agendamento;
        }

        private Mensagem mensagem(Usuario remetente, String conteudo, boolean lida, LocalDateTime enviadaEm) {
            Agendamento agendamento = agendamento();
            Mensagem mensagem = new Mensagem();
            mensagem.setId(UUID.randomUUID());
            mensagem.setAgendamento(agendamento);
            mensagem.setRemetente(remetente);
            mensagem.setConteudo(conteudo);
            mensagem.setLida(lida);
            mensagem.setDataEnvio(enviadaEm);
            return mensagem;
        }

        private Cliente cliente() {
            Cliente cliente = new Cliente();
            cliente.setId(UUID.randomUUID());
            cliente.setNome("Ana Souza");
            return cliente;
        }

        private Empresa estudio() {
            Empresa estudio = new Empresa();
            estudio.setId(UUID.randomUUID());
            estudio.setNome("Estúdio Bela");
            return estudio;
        }

        @Test
        @DisplayName("Agendamento que não existe: 404, sem consultar as mensagens e sem linha de log")
        void agendamentoInexistente(CapturedOutput saida) {
            when(agendamentoRepository.findById(agendamentoId)).thenReturn(Optional.empty());

            RecursoNaoEncontradoException erro = assertThrows(RecursoNaoEncontradoException.class,
                    () -> service.listarMensagens(agendamentoId, adminId));

            assertEquals("Agendamento não encontrado", erro.getMessage());
            verifyNoInteractions(mensagemRepository);
            assertFalse(saida.getOut().contains(agendamentoId.toString()), saida.getOut());
        }

        @Test
        @DisplayName("Devolve as mensagens na ordem do repositório (mais antiga primeiro), no formato que o app recebe")
        void emOrdem() {
            Cliente ana = cliente();
            Empresa bela = estudio();
            Mensagem pergunta = mensagem(ana, TEXTO, false, LocalDateTime.of(2026, 11, 27, 9, 0));
            Mensagem resposta = mensagem(bela, "Pode sim", true, LocalDateTime.of(2026, 11, 27, 9, 5));
            when(agendamentoRepository.findById(agendamentoId)).thenReturn(Optional.of(agendamento()));
            when(mensagemRepository.findByAgendamentoIdOrderByDataEnvioAsc(agendamentoId))
                    .thenReturn(List.of(pergunta, resposta));

            List<MensagemResponse> conversa = service.listarMensagens(agendamentoId, adminId);

            assertEquals(List.of(
                    new MensagemResponse(pergunta.getId(), agendamentoId, ana.getId(), "Ana Souza", TEXTO, false,
                            LocalDateTime.of(2026, 11, 27, 9, 0)),
                    new MensagemResponse(resposta.getId(), agendamentoId, bela.getId(), "Estúdio Bela", "Pode sim",
                            true, LocalDateTime.of(2026, 11, 27, 9, 5))), conversa);
        }

        @Test
        @DisplayName("Agendamento sem mensagens: lista vazia")
        void semMensagens() {
            when(agendamentoRepository.findById(agendamentoId)).thenReturn(Optional.of(agendamento()));
            when(mensagemRepository.findByAgendamentoIdOrderByDataEnvioAsc(agendamentoId)).thenReturn(List.of());

            assertEquals(List.of(), service.listarMensagens(agendamentoId, adminId));
        }

        @Test
        @DisplayName("Ler não muda nada: só a consulta das mensagens, sem marcar como lida nem gravar")
        void lerNaoMudaNada() {
            Mensagem naoLida = mensagem(cliente(), TEXTO, false, LocalDateTime.of(2026, 11, 27, 9, 0));
            when(agendamentoRepository.findById(agendamentoId)).thenReturn(Optional.of(agendamento()));
            when(mensagemRepository.findByAgendamentoIdOrderByDataEnvioAsc(agendamentoId))
                    .thenReturn(List.of(naoLida));

            List<MensagemResponse> conversa = service.listarMensagens(agendamentoId, adminId);

            assertFalse(conversa.get(0).lida());
            assertFalse(naoLida.getLida());
            verify(mensagemRepository).findByAgendamentoIdOrderByDataEnvioAsc(agendamentoId);
            verifyNoMoreInteractions(mensagemRepository);
            verify(agendamentoRepository).findById(agendamentoId);
            verifyNoMoreInteractions(agendamentoRepository);
        }

        @Test
        @DisplayName("Fica no log qual admin abriu qual conversa, sem o texto das mensagens nem os nomes")
        void registraNoLog(CapturedOutput saida) {
            when(agendamentoRepository.findById(agendamentoId)).thenReturn(Optional.of(agendamento()));
            when(mensagemRepository.findByAgendamentoIdOrderByDataEnvioAsc(agendamentoId)).thenReturn(List.of(
                    mensagem(cliente(), TEXTO, false, LocalDateTime.of(2026, 11, 27, 9, 0)),
                    mensagem(estudio(), "Pode sim", false, LocalDateTime.of(2026, 11, 27, 9, 5))));

            service.listarMensagens(agendamentoId, adminId);

            String log = saida.getOut();
            String linha = log.lines()
                    .filter(l -> l.contains("Conversa do agendamento " + agendamentoId + " lida pelo admin " + adminId))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Sem a linha de log da leitura: " + log));
            assertTrue(linha.contains("INFO"), linha);
            assertFalse(log.contains(TEXTO), log);
            assertFalse(log.contains("Pode sim"), log);
            assertFalse(log.contains("Ana Souza"), log);
            assertFalse(log.contains("Estúdio Bela"), log);
        }
    }
}
