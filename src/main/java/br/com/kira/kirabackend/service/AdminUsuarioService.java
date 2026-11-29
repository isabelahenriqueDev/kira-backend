package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.entity.Cliente;
import br.com.kira.kirabackend.domain.entity.Empresa;
import br.com.kira.kirabackend.domain.entity.Endereco;
import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.domain.entity.VerificacaoIdentidade;
import br.com.kira.kirabackend.domain.enums.SituacaoConta;
import br.com.kira.kirabackend.domain.enums.StatusVerificacao;
import br.com.kira.kirabackend.domain.enums.TipoEstabelecimento;
import br.com.kira.kirabackend.domain.enums.TipoUsuario;
import br.com.kira.kirabackend.dto.request.AdminUsuarioFiltro;
import br.com.kira.kirabackend.dto.response.AdminUsuarioDetalheResponse;
import br.com.kira.kirabackend.dto.response.AdminUsuarioResumoResponse;
import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.exception.RecursoNaoEncontradoException;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.repository.AdminUsuarioRepository;
import br.com.kira.kirabackend.repository.AdminUsuarioRepository.Linha;
import br.com.kira.kirabackend.repository.AdminUsuarioRepository.Totais;
import br.com.kira.kirabackend.repository.UsuarioRepository;
import br.com.kira.kirabackend.repository.VerificacaoIdentidadeRepository;
import br.com.kira.kirabackend.util.MascaraDocumento;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Consulta das contas pelo admin: a lista com filtros e os dados de uma conta. Só leitura. */
@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminUsuarioService {

    static final int TAMANHO_MAXIMO = 100;
    // Nome e e-mail têm no máximo 150 caracteres no banco: um texto maior não encontraria nada
    private static final int MAXIMO_NA_BUSCA = 150;

    private final AdminUsuarioRepository consultaRepository;
    private final UsuarioRepository usuarioRepository;
    private final VerificacaoIdentidadeRepository verificacaoRepository;

    /** Duas consultas, a contagem e a página: nenhuma conta é buscada uma a uma. */
    @Transactional(readOnly = true)
    public PaginaResponse<AdminUsuarioResumoResponse> listar(AdminUsuarioFiltro filtro, int pagina, int tamanho) {
        validar(filtro, pagina, tamanho);

        long total = consultaRepository.contar(filtro);
        // Lista vazia ou página depois da última: não há o que buscar
        List<Linha> linhas = (long) pagina * tamanho >= total
                ? List.of()
                : consultaRepository.listar(filtro, pagina, tamanho);
        int paginas = (int) Math.ceil((double) total / tamanho);
        List<AdminUsuarioResumoResponse> itens = linhas.stream().map(AdminUsuarioService::paraResumo).toList();
        return new PaginaResponse<>(itens, pagina, tamanho, total, paginas);
    }

    @Transactional(readOnly = true)
    public AdminUsuarioDetalheResponse detalhar(UUID id) {
        Usuario usuario = usuarioRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Usuário não encontrado"));
        DadosDoTipo dados = dadosDoTipo(usuario);
        boolean excluida = usuario.foiExcluida();
        StatusVerificacao verificacao = verificacaoRepository.findFirstByUsuarioIdOrderByDataCriacaoDesc(id)
                .map(VerificacaoIdentidade::getStatus)
                .orElse(null);
        Totais totais = consultaRepository.totaisDe(id);

        return new AdminUsuarioDetalheResponse(
                usuario.getId(),
                usuario.getNome(),
                usuario.getEmail(),
                usuario.getTelefone(),
                dados.tipo(),
                dados.tipoEstabelecimento(),
                usuario.isEnabled(),
                SituacaoConta.de(usuario.isEnabled(), excluida),
                // Na conta excluída o documento já foi trocado por um valor que não é de ninguém
                excluida ? null : dados.documento(),
                dados.endereco() == null ? null : dados.endereco().getCidade(),
                dados.endereco() == null ? null : dados.endereco().getEstado(),
                verificacao,
                usuario.getDataCriacao(),
                new AdminUsuarioDetalheResponse.Totais(
                        totais.agendamentos(), totais.avaliacoesFeitas(), totais.avaliacoesRecebidas()));
    }

    /** O que muda conforme o tipo da conta. O documento já sai mascarado: o completo não passa daqui. */
    private record DadosDoTipo(TipoUsuario tipo, TipoEstabelecimento tipoEstabelecimento, String documento,
                               Endereco endereco) {}

    private static DadosDoTipo dadosDoTipo(Usuario usuario) {
        if (usuario instanceof Cliente cliente) {
            return new DadosDoTipo(TipoUsuario.CLIENTE, null,
                    MascaraDocumento.mascarar(cliente.getCpf()), cliente.getEndereco());
        }
        if (usuario instanceof Empresa empresa) {
            return new DadosDoTipo(TipoUsuario.EMPRESA, empresa.getTipoEstabelecimento(),
                    documentoDoEstudio(empresa), empresa.getEndereco());
        }
        if (usuario instanceof Admin) {
            return new DadosDoTipo(TipoUsuario.ADMIN, null, null, null);
        }
        // Um tipo de conta novo precisa ser tratado aqui antes de aparecer para o admin com o tipo errado
        throw new IllegalStateException("Tipo de conta desconhecido: " + usuario.getClass().getSimpleName());
    }

    // O estabelecimento se cadastra com CNPJ; a autônoma, só com o CPF
    private static String documentoDoEstudio(Empresa empresa) {
        String cnpj = MascaraDocumento.mascarar(empresa.getCnpj());
        return cnpj != null ? cnpj : MascaraDocumento.mascarar(empresa.getCpf());
    }

    private static AdminUsuarioResumoResponse paraResumo(Linha linha) {
        return new AdminUsuarioResumoResponse(
                linha.id(),
                linha.nome(),
                linha.email(),
                linha.tipo(),
                linha.ativo(),
                SituacaoConta.de(linha.ativo(), linha.excluida()),
                linha.verificacao(),
                linha.dataCriacao());
    }

    private static void validar(AdminUsuarioFiltro filtro, int pagina, int tamanho) {
        if (pagina < 0) {
            throw new RegraDeNegocioException("A página não pode ser negativa");
        }
        if (tamanho < 1 || tamanho > TAMANHO_MAXIMO) {
            throw new RegraDeNegocioException("O tamanho da página deve ser de 1 a " + TAMANHO_MAXIMO);
        }
        if (filtro.busca() != null && filtro.busca().length() > MAXIMO_NA_BUSCA) {
            throw new RegraDeNegocioException("O texto da busca deve ter no máximo " + MAXIMO_NA_BUSCA + " caracteres");
        }
    }
}
