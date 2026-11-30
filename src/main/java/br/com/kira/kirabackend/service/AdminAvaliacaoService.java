package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.enums.TipoAvaliador;
import br.com.kira.kirabackend.dto.response.AdminAvaliacaoResponse;
import br.com.kira.kirabackend.dto.response.AdminContaRefResponse;
import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.repository.AdminAvaliacaoRepository;
import br.com.kira.kirabackend.repository.AdminAvaliacaoRepository.Filtro;
import br.com.kira.kirabackend.repository.AdminAvaliacaoRepository.Linha;
import br.com.kira.kirabackend.service.ListaAdmin.Periodo;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** O que o admin consulta sobre as avaliações do sistema inteiro, dos dois lados. Só leitura. */
@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Transactional(readOnly = true)
public class AdminAvaliacaoService {

    private static final int NOTA_MINIMA = 1;
    private static final int NOTA_MAXIMA = 5;

    private final AdminAvaliacaoRepository repository;

    /** O período vale pelo dia em que a avaliação foi feita, e não pelo dia do atendimento. */
    public PaginaResponse<AdminAvaliacaoResponse> listar(
            TipoAvaliador tipoAvaliador, Integer nota, LocalDate dataInicio, LocalDate dataFim, UUID usuarioId,
            int pagina, int tamanho) {
        ListaAdmin.validarPagina(pagina, tamanho);
        if (nota != null && (nota < NOTA_MINIMA || nota > NOTA_MAXIMA)) {
            throw new RegraDeNegocioException("A nota deve ser de " + NOTA_MINIMA + " a " + NOTA_MAXIMA);
        }
        Periodo periodo = ListaAdmin.periodo(dataInicio, dataFim);
        Filtro filtro = new Filtro(tipoAvaliador, nota, periodo.inicio(), periodo.fim(), usuarioId);

        long total = repository.contar(filtro);
        List<AdminAvaliacaoResponse> itens = ListaAdmin.temItens(total, pagina, tamanho)
                ? repository.buscar(filtro, pagina, tamanho).stream().map(AdminAvaliacaoService::paraResposta).toList()
                : List.of();
        return ListaAdmin.pagina(itens, pagina, tamanho, total);
    }

    private static AdminAvaliacaoResponse paraResposta(Linha linha) {
        return new AdminAvaliacaoResponse(
                linha.id(),
                linha.nota(),
                linha.comentario(),
                linha.tipoAvaliador(),
                new AdminContaRefResponse(linha.clienteId(), linha.clienteNome()),
                new AdminContaRefResponse(linha.estudioId(), linha.estudioNome()),
                linha.agendamentoId(),
                linha.dataCriacao());
    }
}
