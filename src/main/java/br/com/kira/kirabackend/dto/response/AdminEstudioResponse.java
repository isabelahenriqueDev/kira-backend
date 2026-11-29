package br.com.kira.kirabackend.dto.response;

import br.com.kira.kirabackend.domain.enums.CategoriaServico;
import br.com.kira.kirabackend.domain.enums.DiaSemana;
import br.com.kira.kirabackend.domain.enums.TipoEstabelecimento;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/**
 * O que é próprio do estúdio no painel do admin. Fica de fora o que o admin não precisa para acompanhar
 * o estúdio: documento, endereço completo (só cidade e estado) e a comissão das funcionárias.
 */
public record AdminEstudioResponse(
        UUID id,
        String nome,
        TipoEstabelecimento tipoEstabelecimento,
        String descricao,
        String especialidades,
        String cidade,
        String estado,
        Double notaMedia,
        long totalAvaliacoes,
        long fotosPortfolio,
        List<Servico> servicos,
        List<Funcionaria> funcionarias,
        List<Horario> horarios
) {

    public record Servico(
            UUID id,
            String nome,
            CategoriaServico categoria,
            BigDecimal preco,
            Integer duracaoMinutos,
            Boolean ativo
    ) {}

    public record Funcionaria(UUID id, String nome, Boolean ativo) {}

    public record Horario(DiaSemana diaSemana, LocalTime horaInicio, LocalTime horaFim) {}
}
