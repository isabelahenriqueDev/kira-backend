package br.com.kira.kirabackend.repository;

import br.com.kira.kirabackend.domain.enums.TipoAvaliador;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Lista de avaliações do painel do admin, no mesmo molde da {@link AdminAgendamentoRepository}:
 * consulta fixa, filtro vazio nulo e os nomes das duas contas na própria consulta da página.
 */
@Repository
@RequiredArgsConstructor
public class AdminAvaliacaoRepository {

    /** O período já vem pronto, [inicio, fim), pela data em que a avaliação foi feita. Lado nulo fica aberto. */
    public record Filtro(
            TipoAvaliador tipoAvaliador, Integer nota, LocalDateTime inicio, LocalDateTime fim, UUID usuarioId) {}

    public record Linha(
            UUID id,
            Integer nota,
            String comentario,
            TipoAvaliador tipoAvaliador,
            UUID clienteId,
            String clienteNome,
            UUID estudioId,
            String estudioNome,
            UUID agendamentoId,
            LocalDateTime dataCriacao
    ) {}

    private static final String FILTROS = """
            WHERE (CAST(:tipoAvaliador AS text) IS NULL OR a.tipo_avaliador = :tipoAvaliador)
              AND (CAST(:nota AS integer) IS NULL OR a.nota = :nota)
              AND (CAST(:inicio AS timestamp) IS NULL OR a.data_criacao >= :inicio)
              AND (CAST(:fim AS timestamp) IS NULL OR a.data_criacao < :fim)
              AND (CAST(:usuarioId AS uuid) IS NULL
                OR a.cliente_id = CAST(:usuarioId AS uuid) OR a.empresa_id = CAST(:usuarioId AS uuid))
            """;

    // Sem as junções: os filtros só olham a avaliação, e a cliente e o estúdio são obrigatórios nela
    private static final String CONTAR = "SELECT count(*) FROM avaliacao a\n" + FILTROS;

    // O id no fim mantém a ordem estável entre as páginas
    private static final String BUSCAR = """
            SELECT a.id, a.nota, a.comentario, a.tipo_avaliador, a.cliente_id, c.nome AS cliente_nome,
              a.empresa_id, e.nome AS estudio_nome, a.agendamento_id, a.data_criacao
            FROM avaliacao a
              JOIN usuario c ON c.id = a.cliente_id
              JOIN usuario e ON e.id = a.empresa_id
            """ + FILTROS + """
            ORDER BY a.data_criacao DESC, a.id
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
                .addValue("tipoAvaliador",
                        filtro.tipoAvaliador() == null ? null : filtro.tipoAvaliador().name(), Types.VARCHAR)
                .addValue("nota", filtro.nota(), Types.INTEGER)
                .addValue("inicio", filtro.inicio(), Types.TIMESTAMP)
                .addValue("fim", filtro.fim(), Types.TIMESTAMP)
                // Vai como texto e vira uuid no CAST do SQL: assim o filtro vazio é um nulo comum, como os outros
                .addValue("usuarioId", filtro.usuarioId() == null ? null : filtro.usuarioId().toString(), Types.VARCHAR);
    }

    private static Linha linha(ResultSet rs) throws SQLException {
        return new Linha(
                rs.getObject("id", UUID.class),
                rs.getInt("nota"),
                rs.getString("comentario"),
                TipoAvaliador.valueOf(rs.getString("tipo_avaliador")),
                rs.getObject("cliente_id", UUID.class),
                rs.getString("cliente_nome"),
                rs.getObject("empresa_id", UUID.class),
                rs.getString("estudio_nome"),
                rs.getObject("agendamento_id", UUID.class),
                rs.getObject("data_criacao", LocalDateTime.class));
    }
}
