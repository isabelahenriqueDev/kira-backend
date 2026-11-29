package br.com.kira.kirabackend.repository;

import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.domain.enums.StatusAgendamento;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.Map;

import static br.com.kira.kirabackend.repository.AdminUsuarioRepository.CONTA_EXCLUIDA;

/**
 * Contagens gerais para o admin. O período vale pela data de criação de cada coisa, em [inicio, fim):
 * o fim é exclusivo, e uma ponta nula deixa aquele lado aberto.
 */
@Repository
@RequiredArgsConstructor
public class AdminIndicadoresRepository {

    public record Totais(long clientes, long estudios, long avaliacoes, long verificacoesEmAnalise) {}

    private static final String NO_PERIODO = "(CAST(:inicio AS timestamp) IS NULL OR t.data_criacao >= :inicio)"
            + " AND (CAST(:fim AS timestamp) IS NULL OR t.data_criacao < :fim)";

    // Conta excluída fica de fora e a bloqueada conta. A tabela admin não entra
    private static final String NAO_EXCLUIDA = " WHERE NOT " + CONTA_EXCLUIDA;

    // Cada coisa contada entra com a sua data de criação, para o período ser aplicado uma vez só
    private static final String CONTADOS =
            "SELECT 'CLIENTE' AS origem, u.data_criacao FROM cliente c JOIN usuario u ON u.id = c.id" + NAO_EXCLUIDA
            + " UNION ALL"
            + " SELECT 'ESTUDIO', u.data_criacao FROM empresa e JOIN usuario u ON u.id = e.id" + NAO_EXCLUIDA
            + " UNION ALL"
            + " SELECT 'AVALIACAO', av.data_criacao FROM avaliacao av"
            + " UNION ALL"
            + " SELECT 'VERIFICACAO', vi.data_criacao FROM verificacao_identidade vi WHERE vi.status = 'IN_REVIEW'";

    private static final String TOTAIS = """
            SELECT
              count(*) FILTER (WHERE t.origem = 'CLIENTE') AS clientes,
              count(*) FILTER (WHERE t.origem = 'ESTUDIO') AS estudios,
              count(*) FILTER (WHERE t.origem = 'AVALIACAO') AS avaliacoes,
              count(*) FILTER (WHERE t.origem = 'VERIFICACAO') AS verificacoes_em_analise
            FROM (
            """
            + CONTADOS + ") t WHERE " + NO_PERIODO;

    private static final String AGENDAMENTOS_POR_STATUS =
            "SELECT t.status, count(*) AS quantidade FROM agendamento t WHERE " + NO_PERIODO + " GROUP BY t.status";

    private final NamedParameterJdbcTemplate jdbc;

    public Totais totais(LocalDateTime inicio, LocalDateTime fim) {
        MapSqlParameterSource parametros = periodo(inicio, fim)
                .addValue("prefixoExcluida", Usuario.PREFIXO_EMAIL_CONTA_EXCLUIDA, Types.VARCHAR);
        return jdbc.queryForObject(TOTAIS, parametros, (rs, numero) -> new Totais(
                rs.getLong("clientes"),
                rs.getLong("estudios"),
                rs.getLong("avaliacoes"),
                rs.getLong("verificacoes_em_analise")));
    }

    /** Só os status que têm agendamento no período: quem monta a resposta completa os que faltam com zero. */
    public Map<StatusAgendamento, Long> agendamentosPorStatus(LocalDateTime inicio, LocalDateTime fim) {
        return jdbc.query(AGENDAMENTOS_POR_STATUS, periodo(inicio, fim), (ResultSet rs) -> {
            Map<StatusAgendamento, Long> porStatus = new EnumMap<>(StatusAgendamento.class);
            while (rs.next()) {
                porStatus.put(StatusAgendamento.valueOf(rs.getString("status")), rs.getLong("quantidade"));
            }
            return porStatus;
        });
    }

    private static MapSqlParameterSource periodo(LocalDateTime inicio, LocalDateTime fim) {
        return new MapSqlParameterSource()
                .addValue("inicio", inicio, Types.TIMESTAMP)
                .addValue("fim", fim, Types.TIMESTAMP);
    }
}
