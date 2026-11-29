package br.com.kira.kirabackend.repository;

import br.com.kira.kirabackend.domain.enums.FormaPagamento;
import br.com.kira.kirabackend.domain.enums.StatusAgendamento;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Lista de agendamentos do painel do admin. Consulta fixa, como a da busca de estúdios: filtro vazio vai nulo
 * e não restringe nada, e os valores vão sempre como parâmetros. Os nomes vêm na mesma consulta da página:
 * nenhuma conta é carregada inteira e não há consulta por linha.
 */
@Repository
@RequiredArgsConstructor
public class AdminAgendamentoRepository {

    /** O período já vem pronto, [inicio, fim), pelo começo do atendimento. Lado nulo fica aberto. */
    public record Filtro(StatusAgendamento status, LocalDateTime inicio, LocalDateTime fim, UUID usuarioId) {}

    public record Linha(
            UUID id,
            StatusAgendamento status,
            LocalDateTime dataHoraInicio,
            LocalDateTime dataHoraFim,
            BigDecimal valor,
            FormaPagamento formaPagamento,
            UUID clienteId,
            String clienteNome,
            UUID estudioId,
            String estudioNome,
            String servico,
            String funcionaria,
            LocalDateTime dataCriacao
    ) {}

    private static final String FILTROS = """
            WHERE (CAST(:status AS text) IS NULL OR a.status = :status)
              AND (CAST(:inicio AS timestamp) IS NULL OR a.data_hora_inicio >= :inicio)
              AND (CAST(:fim AS timestamp) IS NULL OR a.data_hora_inicio < :fim)
              AND (CAST(:usuarioId AS uuid) IS NULL
                OR a.cliente_id = CAST(:usuarioId AS uuid) OR a.empresa_id = CAST(:usuarioId AS uuid))
            """;

    // Sem as junções: os filtros só olham o agendamento, e cliente, estúdio e serviço são obrigatórios nele
    private static final String CONTAR = "SELECT count(*) FROM agendamento a\n" + FILTROS;

    // Agendamento antigo, sem valor gravado, mostra o preço atual do serviço (Agendamento.valorCombinado).
    // O id no fim mantém a ordem estável entre as páginas
    private static final String BUSCAR = """
            SELECT a.id, a.status, a.data_hora_inicio, a.data_hora_fim, coalesce(a.valor, s.preco) AS valor,
              a.forma_pagamento, a.cliente_id, c.nome AS cliente_nome, a.empresa_id, e.nome AS estudio_nome,
              s.nome AS servico_nome, f.nome AS funcionaria_nome, a.data_criacao
            FROM agendamento a
              JOIN usuario c ON c.id = a.cliente_id
              JOIN usuario e ON e.id = a.empresa_id
              JOIN servico s ON s.id = a.servico_id
              LEFT JOIN funcionaria f ON f.id = a.funcionaria_id
            """ + FILTROS + """
            ORDER BY a.data_hora_inicio DESC, a.id
            LIMIT :limite OFFSET :deslocamento
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public long contar(Filtro filtro) {
        Long total = jdbc.queryForObject(CONTAR, parametros(filtro), Long.class);
        return total == null ? 0 : total;
    }

    public List<Linha> buscar(Filtro filtro, int pagina, int tamanho) {
        MapSqlParameterSource parametros = parametros(filtro)
                .addValue("limite", tamanho)
                .addValue("deslocamento", (long) pagina * tamanho);
        return jdbc.query(BUSCAR, parametros, (rs, numero) -> linha(rs));
    }

    private static MapSqlParameterSource parametros(Filtro filtro) {
        return new MapSqlParameterSource()
                .addValue("status", filtro.status() == null ? null : filtro.status().name(), Types.VARCHAR)
                .addValue("inicio", filtro.inicio(), Types.TIMESTAMP)
                .addValue("fim", filtro.fim(), Types.TIMESTAMP)
                // Vai como texto e vira uuid no CAST do SQL: assim o filtro vazio é um nulo comum, como os outros
                .addValue("usuarioId", filtro.usuarioId() == null ? null : filtro.usuarioId().toString(), Types.VARCHAR);
    }

    private static Linha linha(ResultSet rs) throws SQLException {
        String formaPagamento = rs.getString("forma_pagamento");
        return new Linha(
                rs.getObject("id", UUID.class),
                StatusAgendamento.valueOf(rs.getString("status")),
                rs.getObject("data_hora_inicio", LocalDateTime.class),
                rs.getObject("data_hora_fim", LocalDateTime.class),
                rs.getBigDecimal("valor"),
                formaPagamento == null ? null : FormaPagamento.valueOf(formaPagamento),
                rs.getObject("cliente_id", UUID.class),
                rs.getString("cliente_nome"),
                rs.getObject("empresa_id", UUID.class),
                rs.getString("estudio_nome"),
                rs.getString("servico_nome"),
                rs.getString("funcionaria_nome"),
                rs.getObject("data_criacao", LocalDateTime.class));
    }
}
