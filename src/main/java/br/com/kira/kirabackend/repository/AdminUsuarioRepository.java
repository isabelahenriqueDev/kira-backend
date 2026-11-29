package br.com.kira.kirabackend.repository;

import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.domain.enums.FiltroVerificacao;
import br.com.kira.kirabackend.domain.enums.StatusVerificacao;
import br.com.kira.kirabackend.domain.enums.TipoUsuario;
import br.com.kira.kirabackend.dto.request.AdminUsuarioFiltro;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static br.com.kira.kirabackend.repository.BuscaEstudioRepository.SEM_ACENTO_FIM;
import static br.com.kira.kirabackend.repository.BuscaEstudioRepository.SEM_ACENTO_INICIO;

/**
 * Consultas do admin sobre as contas. SQL fixo, como na busca de estúdios: filtro vazio vai nulo e não
 * restringe nada, e os valores vão sempre como parâmetros.
 */
@Repository
@RequiredArgsConstructor
public class AdminUsuarioRepository {

    public record Linha(UUID id, String nome, String email, TipoUsuario tipo, boolean ativo, boolean excluida,
                        StatusVerificacao verificacao, LocalDateTime dataCriacao) {}

    public record Totais(long agendamentos, long avaliacoesFeitas, long avaliacoesRecebidas) {}

    /**
     * A regra de {@link Usuario#foiExcluida()} em SQL, para a tabela usuario com o apelido "u": o e-mail
     * começa com o prefixo da conta excluída e não tem "@". Quem usa informa o parâmetro :prefixoExcluida.
     */
    static final String CONTA_EXCLUIDA = "(starts_with(u.email, :prefixoExcluida) AND strpos(u.email, '@') = 0)";

    private static final String CONTEM_BUSCA = SEM_ACENTO_FIM + " LIKE :busca ESCAPE '\\'";

    // A herança JOINED não grava o tipo em usuario: ele vem de qual tabela filha tem a linha.
    // A verificação é a tentativa mais recente, como em VerificacaoIdentidadeRepository
    private static final String BASE = """
            SELECT u.id, u.nome, u.email, u.ativo, u.data_criacao,
              CASE WHEN c.id IS NOT NULL THEN 'CLIENTE'
                   WHEN e.id IS NOT NULL THEN 'EMPRESA'
                   WHEN a.id IS NOT NULL THEN 'ADMIN' END AS tipo,
              (SELECT vi.status FROM verificacao_identidade vi WHERE vi.usuario_id = u.id
                ORDER BY vi.data_criacao DESC LIMIT 1) AS verificacao,
            """
            + CONTA_EXCLUIDA + " AS excluida"
            + """

            FROM usuario u
              LEFT JOIN cliente c ON c.id = u.id
              LEFT JOIN empresa e ON e.id = u.id
              LEFT JOIN admin a ON a.id = u.id
            """;

    private static final String FILTROS = """
            WHERE (CAST(:tipo AS text) IS NULL OR b.tipo = :tipo)
              AND (CAST(:ativo AS boolean) IS NULL OR b.ativo = :ativo)
              AND (CAST(:verificacao AS text) IS NULL OR b.verificacao = :verificacao)
              AND (CAST(:semVerificacao AS boolean) = false OR b.verificacao IS NULL)
              AND (CAST(:busca AS text) IS NULL
            """
            + " OR " + SEM_ACENTO_INICIO + "b.nome" + CONTEM_BUSCA
            + " OR " + SEM_ACENTO_INICIO + "b.email" + CONTEM_BUSCA + ")";

    private static final String CONTAR = "SELECT count(*) FROM (" + BASE + ") b " + FILTROS;

    // A mais nova primeiro; o id no fim mantém a ordem estável entre as páginas
    private static final String LISTAR = "SELECT * FROM (" + BASE + ") b " + FILTROS + """

            ORDER BY b.data_criacao DESC, b.id
            LIMIT :limite OFFSET :deslocamento
            """;

    // A conta é cliente ou estúdio, nunca os dois: o id dela só aparece de um dos lados.
    // Quem fez a avaliação é o lado gravado em tipo_avaliador; o outro lado a recebeu
    private static final String TOTAIS = """
            SELECT
              (SELECT count(*) FROM agendamento ag
                WHERE ag.cliente_id = :id OR ag.empresa_id = :id) AS agendamentos,
              (SELECT count(*) FROM avaliacao av
                WHERE (av.cliente_id = :id AND av.tipo_avaliador = 'CLIENTE')
                   OR (av.empresa_id = :id AND av.tipo_avaliador = 'EMPRESA')) AS avaliacoes_feitas,
              (SELECT count(*) FROM avaliacao av
                WHERE (av.cliente_id = :id AND av.tipo_avaliador = 'EMPRESA')
                   OR (av.empresa_id = :id AND av.tipo_avaliador = 'CLIENTE')) AS avaliacoes_recebidas
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public long contar(AdminUsuarioFiltro filtro) {
        Long total = jdbc.queryForObject(CONTAR, parametros(filtro), Long.class);
        return total == null ? 0 : total;
    }

    public List<Linha> listar(AdminUsuarioFiltro filtro, int pagina, int tamanho) {
        MapSqlParameterSource parametros = parametros(filtro)
                .addValue("limite", tamanho)
                .addValue("deslocamento", (long) pagina * tamanho);
        return jdbc.query(LISTAR, parametros, (rs, numero) -> {
            String verificacao = rs.getString("verificacao");
            return new Linha(
                    rs.getObject("id", UUID.class),
                    rs.getString("nome"),
                    rs.getString("email"),
                    TipoUsuario.valueOf(rs.getString("tipo")),
                    rs.getBoolean("ativo"),
                    rs.getBoolean("excluida"),
                    verificacao == null ? null : StatusVerificacao.valueOf(verificacao),
                    rs.getObject("data_criacao", LocalDateTime.class));
        });
    }

    /** Agendamentos (em qualquer status) e avaliações da conta, numa consulta só. */
    public Totais totaisDe(UUID usuarioId) {
        return jdbc.queryForObject(TOTAIS, new MapSqlParameterSource("id", usuarioId), (rs, numero) -> new Totais(
                rs.getLong("agendamentos"),
                rs.getLong("avaliacoes_feitas"),
                rs.getLong("avaliacoes_recebidas")));
    }

    private static MapSqlParameterSource parametros(AdminUsuarioFiltro filtro) {
        // "Sem verificação" não é um status gravado: é a conta sem nenhuma tentativa
        boolean semVerificacao = filtro.verificacao() == FiltroVerificacao.SEM_VERIFICACAO;
        String status = filtro.verificacao() == null || semVerificacao ? null : filtro.verificacao().name();
        return new MapSqlParameterSource()
                .addValue("prefixoExcluida", Usuario.PREFIXO_EMAIL_CONTA_EXCLUIDA, Types.VARCHAR)
                .addValue("busca", BuscaEstudioRepository.padraoContem(filtro.busca()), Types.VARCHAR)
                .addValue("tipo", filtro.tipo() == null ? null : filtro.tipo().name(), Types.VARCHAR)
                .addValue("ativo", filtro.ativo(), Types.BOOLEAN)
                .addValue("verificacao", status, Types.VARCHAR)
                .addValue("semVerificacao", semVerificacao, Types.BOOLEAN);
    }
}
