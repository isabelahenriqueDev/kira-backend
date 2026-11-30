package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.enums.StatusAgendamento;
import br.com.kira.kirabackend.dto.response.AdminAgendamentoResponse;
import br.com.kira.kirabackend.dto.response.AdminContaRefResponse;
import br.com.kira.kirabackend.dto.response.MensagemResponse;
import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.exception.RecursoNaoEncontradoException;
import br.com.kira.kirabackend.repository.AdminAgendamentoRepository;
import br.com.kira.kirabackend.repository.AdminAgendamentoRepository.Filtro;
import br.com.kira.kirabackend.repository.AdminAgendamentoRepository.Linha;
import br.com.kira.kirabackend.repository.AgendamentoRepository;
import br.com.kira.kirabackend.repository.MensagemRepository;
import br.com.kira.kirabackend.service.ListaAdmin.Periodo;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** O que o admin consulta sobre os agendamentos do sistema inteiro. Só leitura. */
@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Transactional(readOnly = true)
public class AdminAgendamentoService {

    private static final Logger log = LoggerFactory.getLogger(AdminAgendamentoService.class);

    private final AdminAgendamentoRepository repository;
    private final AgendamentoRepository agendamentoRepository;
    private final MensagemRepository mensagemRepository;

    /** O período vale pelo dia do atendimento, e não pelo dia em que o agendamento foi criado. */
    public PaginaResponse<AdminAgendamentoResponse> listar(
            StatusAgendamento status, LocalDate dataInicio, LocalDate dataFim, UUID usuarioId, int pagina, int tamanho) {
        ListaAdmin.validarPagina(pagina, tamanho);
        Periodo periodo = ListaAdmin.periodo(dataInicio, dataFim);
        Filtro filtro = new Filtro(status, periodo.inicio(), periodo.fim(), usuarioId);

        long total = repository.contar(filtro);
        List<AdminAgendamentoResponse> itens = ListaAdmin.temItens(total, pagina, tamanho)
                ? repository.buscar(filtro, pagina, tamanho).stream().map(AdminAgendamentoService::paraResposta).toList()
                : List.of();
        return ListaAdmin.pagina(itens, pagina, tamanho, total);
    }

    /**
     * A conversa de um agendamento, para atender um chamado de suporte. Ler não muda nada: nenhuma mensagem é
     * marcada como lida e ninguém é avisado. Por ser mensagem privada, fica no log qual admin abriu qual conversa.
     */
    public List<MensagemResponse> listarMensagens(UUID agendamentoId, UUID adminId) {
        if (!agendamentoRepository.existsById(agendamentoId)) {
            throw new RecursoNaoEncontradoException("Agendamento não encontrado");
        }
        // Só a cliente e o estúdio escrevem na conversa: o nome de quem enviou custa no máximo duas consultas a mais
        List<MensagemResponse> mensagens = mensagemRepository.findByAgendamentoIdOrderByDataEnvioAsc(agendamentoId)
                .stream()
                .map(MensagemResponse::from)
                .toList();
        // Só os ids: o texto das mensagens e os nomes não vão para o log. O id do admin chega junto com o pedido:
        // sem quebra de linha, ele não consegue abrir uma linha falsa no log (um UUID nunca tem, e isto garante)
        String quemLeu = String.valueOf(adminId).replaceAll("[\n\r]", "_");
        log.info("Conversa do agendamento {} lida pelo admin {}", agendamentoId, quemLeu);
        return mensagens;
    }

    private static AdminAgendamentoResponse paraResposta(Linha linha) {
        return new AdminAgendamentoResponse(
                linha.id(),
                linha.status(),
                linha.dataHoraInicio(),
                linha.dataHoraFim(),
                linha.valor(),
                linha.formaPagamento(),
                new AdminContaRefResponse(linha.clienteId(), linha.clienteNome()),
                new AdminContaRefResponse(linha.estudioId(), linha.estudioNome()),
                linha.servico(),
                linha.funcionaria(),
                linha.dataCriacao());
    }
}
