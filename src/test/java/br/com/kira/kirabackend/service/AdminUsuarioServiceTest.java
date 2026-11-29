package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.entity.Cliente;
import br.com.kira.kirabackend.domain.entity.Empresa;
import br.com.kira.kirabackend.domain.entity.Endereco;
import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.domain.entity.VerificacaoIdentidade;
import br.com.kira.kirabackend.domain.enums.FiltroVerificacao;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminUsuarioServiceTest {

    private static final AdminUsuarioFiltro SEM_FILTRO = new AdminUsuarioFiltro(null, null, null, null);
    private static final LocalDateTime CRIADA_EM = LocalDateTime.of(2026, 11, 20, 14, 3, 11);
    private static final String HASH = "$2a$10$abcdefghijklmnopqrstuvABCDEFGHIJKLMNOPQRSTUVWXYZ012345";

    @Mock
    private AdminUsuarioRepository consultaRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private VerificacaoIdentidadeRepository verificacaoRepository;

    @InjectMocks
    private AdminUsuarioService service;

    // ---------- lista: validação ----------

    @Test
    @DisplayName("Lista: página negativa é recusada sem consultar o banco")
    void paginaNegativa() {
        RegraDeNegocioException erro = assertThrows(RegraDeNegocioException.class,
                () -> service.listar(SEM_FILTRO, -1, 20));

        assertEquals("A página não pode ser negativa", erro.getMessage());
        verifyNoInteractions(consultaRepository);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 101, 1000})
    @DisplayName("Lista: tamanho fora de 1 a 100 é recusado sem consultar o banco")
    void tamanhoForaDoLimite(int tamanho) {
        RegraDeNegocioException erro = assertThrows(RegraDeNegocioException.class,
                () -> service.listar(SEM_FILTRO, 0, tamanho));

        assertEquals("O tamanho da página deve ser de 1 a 100", erro.getMessage());
        verifyNoInteractions(consultaRepository);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    @DisplayName("Lista: os tamanhos 1 e 100, nas pontas do limite, são aceitos")
    void tamanhoNasPontas(int tamanho) {
        assertDoesNotThrow(() -> service.listar(SEM_FILTRO, 0, tamanho));
    }

    @Test
    @DisplayName("Lista: busca com mais de 150 caracteres é recusada; com 150, passa")
    void buscaLonga() {
        AdminUsuarioFiltro noLimite = new AdminUsuarioFiltro("a".repeat(150), null, null, null);
        AdminUsuarioFiltro acima = new AdminUsuarioFiltro("a".repeat(151), null, null, null);

        assertDoesNotThrow(() -> service.listar(noLimite, 0, 20));
        RegraDeNegocioException erro = assertThrows(RegraDeNegocioException.class,
                () -> service.listar(acima, 0, 20));

        assertEquals("O texto da busca deve ter no máximo 150 caracteres", erro.getMessage());
        verify(consultaRepository, never()).contar(acima);
    }

    // ---------- lista: paginação ----------

    @Test
    @DisplayName("Lista sem resultado: só conta, devolve lista vazia e zero páginas")
    void semResultado() {
        when(consultaRepository.contar(SEM_FILTRO)).thenReturn(0L);

        PaginaResponse<AdminUsuarioResumoResponse> pagina = service.listar(SEM_FILTRO, 0, 20);

        assertEquals(new PaginaResponse<>(List.of(), 0, 20, 0, 0), pagina);
        verify(consultaRepository, never()).listar(any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("Lista: página depois da última vem vazia, com os totais certos, sem buscar a página")
    void paginaAlemDoFim() {
        when(consultaRepository.contar(SEM_FILTRO)).thenReturn(5L);

        PaginaResponse<AdminUsuarioResumoResponse> pagina = service.listar(SEM_FILTRO, 3, 2);

        assertEquals(new PaginaResponse<>(List.of(), 3, 2, 5, 3), pagina);
        verify(consultaRepository, never()).listar(any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("Lista: número de página enorme não estoura a conta e também vem vazia")
    void paginaEnorme() {
        when(consultaRepository.contar(SEM_FILTRO)).thenReturn(10L);

        PaginaResponse<AdminUsuarioResumoResponse> pagina = service.listar(SEM_FILTRO, Integer.MAX_VALUE, 100);

        assertTrue(pagina.itens().isEmpty());
        assertEquals(10, pagina.totalItens());
        verify(consultaRepository, never()).listar(any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("Lista: a última página, mesmo incompleta, é buscada com a página e o tamanho pedidos")
    void ultimaPaginaIncompleta() {
        when(consultaRepository.contar(SEM_FILTRO)).thenReturn(5L);
        when(consultaRepository.listar(SEM_FILTRO, 2, 2)).thenReturn(List.of(linha(true, false)));

        PaginaResponse<AdminUsuarioResumoResponse> pagina = service.listar(SEM_FILTRO, 2, 2);

        assertEquals(1, pagina.itens().size());
        assertEquals(2, pagina.pagina());
        assertEquals(2, pagina.tamanho());
        assertEquals(5, pagina.totalItens());
        assertEquals(3, pagina.totalPaginas());
    }

    @ParameterizedTest
    @CsvSource({"1, 1", "20, 1", "21, 2", "40, 2", "41, 3"})
    @DisplayName("Lista: o total de páginas arredonda para cima")
    void totalDePaginas(long total, int paginasEsperadas) {
        when(consultaRepository.contar(SEM_FILTRO)).thenReturn(total);
        when(consultaRepository.listar(SEM_FILTRO, 0, 20)).thenReturn(List.of());

        assertEquals(paginasEsperadas, service.listar(SEM_FILTRO, 0, 20).totalPaginas());
    }

    @Test
    @DisplayName("Lista: a contagem e a página recebem o mesmo filtro que chegou")
    void repassaOFiltro() {
        AdminUsuarioFiltro filtro = new AdminUsuarioFiltro("ana", TipoUsuario.CLIENTE, false, FiltroVerificacao.IN_REVIEW);
        when(consultaRepository.contar(filtro)).thenReturn(1L);
        when(consultaRepository.listar(filtro, 0, 20)).thenReturn(List.of(linha(false, false)));

        service.listar(filtro, 0, 20);

        verify(consultaRepository).contar(filtro);
        verify(consultaRepository).listar(filtro, 0, 20);
    }

    // ---------- lista: montagem ----------

    @Test
    @DisplayName("Lista: cada linha vira um item com os mesmos dados, na mesma ordem")
    void montaOsItens() {
        UUID primeira = UUID.randomUUID();
        UUID segunda = UUID.randomUUID();
        when(consultaRepository.contar(SEM_FILTRO)).thenReturn(2L);
        when(consultaRepository.listar(SEM_FILTRO, 0, 20)).thenReturn(List.of(
                new Linha(primeira, "Ana Souza", "ana@exemplo.com", TipoUsuario.CLIENTE, true, false,
                        StatusVerificacao.VERIFIED, CRIADA_EM),
                new Linha(segunda, "Estúdio Bela", "bela@exemplo.com", TipoUsuario.EMPRESA, true, false, null,
                        CRIADA_EM.minusDays(1))));

        List<AdminUsuarioResumoResponse> itens = service.listar(SEM_FILTRO, 0, 20).itens();

        assertEquals(List.of(
                new AdminUsuarioResumoResponse(primeira, "Ana Souza", "ana@exemplo.com", TipoUsuario.CLIENTE, true,
                        SituacaoConta.ATIVA, StatusVerificacao.VERIFIED, CRIADA_EM),
                new AdminUsuarioResumoResponse(segunda, "Estúdio Bela", "bela@exemplo.com", TipoUsuario.EMPRESA, true,
                        SituacaoConta.ATIVA, null, CRIADA_EM.minusDays(1))), itens);
    }

    @ParameterizedTest
    @CsvSource({"true, false, ATIVA", "false, false, BLOQUEADA", "false, true, EXCLUIDA"})
    @DisplayName("Lista: a situação sai do campo ativo e da marca de conta excluída")
    void situacaoNaLista(boolean ativo, boolean excluida, SituacaoConta esperada) {
        when(consultaRepository.contar(SEM_FILTRO)).thenReturn(1L);
        when(consultaRepository.listar(SEM_FILTRO, 0, 20)).thenReturn(List.of(linha(ativo, excluida)));

        AdminUsuarioResumoResponse item = service.listar(SEM_FILTRO, 0, 20).itens().get(0);

        assertEquals(esperada, item.situacao());
        assertEquals(ativo, item.ativo());
    }

    // ---------- detalhe ----------

    @Test
    @DisplayName("Detalhe: conta que não existe responde 404 com \"Usuário não encontrado\"")
    void detalheInexistente() {
        UUID id = UUID.randomUUID();
        when(usuarioRepository.findById(id)).thenReturn(Optional.empty());

        RecursoNaoEncontradoException erro = assertThrows(RecursoNaoEncontradoException.class,
                () -> service.detalhar(id));

        assertEquals("Usuário não encontrado", erro.getMessage());
        verifyNoInteractions(consultaRepository, verificacaoRepository);
    }

    @Test
    @DisplayName("Detalhe de cliente: dados da conta, CPF mascarado, cidade e estado, sem tipo de estabelecimento")
    void detalheDeCliente() {
        Cliente cliente = conta(new Cliente(), "Ana Souza", "ana@exemplo.com");
        cliente.setCpf("52998224725");
        cliente.setEndereco(endereco());
        when(consultaRepository.totaisDe(cliente.getId())).thenReturn(new Totais(14, 3, 9));

        AdminUsuarioDetalheResponse detalhe = service.detalhar(cliente.getId());

        assertEquals(new AdminUsuarioDetalheResponse(cliente.getId(), "Ana Souza", "ana@exemplo.com", "62999990000",
                TipoUsuario.CLIENTE, null, true, SituacaoConta.ATIVA, "***.982.247-**", "Goiânia", "GO", null,
                CRIADA_EM, new AdminUsuarioDetalheResponse.Totais(14, 3, 9)), detalhe);
    }

    @Test
    @DisplayName("Detalhe de estúdio com CNPJ: mostra o CNPJ mascarado, mesmo havendo CPF, e o tipo de estabelecimento")
    void detalheDeEstudioComCnpj() {
        Empresa empresa = conta(new Empresa(), "Estúdio Bela", "bela@exemplo.com");
        empresa.setCnpj("11.444.777/0001-61");
        empresa.setCpf("52998224725");
        empresa.setTipoEstabelecimento(TipoEstabelecimento.ESTABELECIMENTO);
        empresa.setEndereco(endereco());
        semTotais(empresa);

        AdminUsuarioDetalheResponse detalhe = service.detalhar(empresa.getId());

        assertEquals(TipoUsuario.EMPRESA, detalhe.tipo());
        assertEquals(TipoEstabelecimento.ESTABELECIMENTO, detalhe.tipoEstabelecimento());
        assertEquals("**.444.777/0001-**", detalhe.documento());
        assertEquals("Goiânia", detalhe.cidade());
        assertEquals("GO", detalhe.estado());
    }

    @Test
    @DisplayName("Detalhe de estúdio sem CNPJ: mostra o CPF mascarado")
    void detalheDeEstudioSoComCpf() {
        Empresa autonoma = conta(new Empresa(), "Manicure Íris", "iris@exemplo.com");
        autonoma.setCpf("390.533.447-05");
        autonoma.setTipoEstabelecimento(TipoEstabelecimento.AUTONOMA);
        semTotais(autonoma);

        AdminUsuarioDetalheResponse detalhe = service.detalhar(autonoma.getId());

        assertEquals(TipoEstabelecimento.AUTONOMA, detalhe.tipoEstabelecimento());
        assertEquals("***.533.447-**", detalhe.documento());
    }

    @Test
    @DisplayName("Detalhe de estúdio sem nenhum documento gravado: documento nulo")
    void detalheDeEstudioSemDocumento() {
        Empresa empresa = conta(new Empresa(), "Estúdio Antigo", "antigo@exemplo.com");
        semTotais(empresa);

        assertNull(service.detalhar(empresa.getId()).documento());
    }

    @Test
    @DisplayName("Detalhe de admin: sem documento, sem endereço e sem tipo de estabelecimento")
    void detalheDeAdmin() {
        Admin admin = conta(new Admin(), "Admin", "admin@exemplo.com");
        semTotais(admin);

        AdminUsuarioDetalheResponse detalhe = service.detalhar(admin.getId());

        assertEquals(TipoUsuario.ADMIN, detalhe.tipo());
        assertNull(detalhe.tipoEstabelecimento());
        assertNull(detalhe.documento());
        assertNull(detalhe.cidade());
        assertNull(detalhe.estado());
        assertEquals(new AdminUsuarioDetalheResponse.Totais(0, 0, 0), detalhe.totais());
    }

    @Test
    @DisplayName("Detalhe de conta sem endereço: cidade e estado nulos")
    void detalheSemEndereco() {
        Cliente cliente = conta(new Cliente(), "Bia", "bia@exemplo.com");
        cliente.setCpf("52998224725");
        semTotais(cliente);

        AdminUsuarioDetalheResponse detalhe = service.detalhar(cliente.getId());

        assertNull(detalhe.cidade());
        assertNull(detalhe.estado());
    }

    @Test
    @DisplayName("Detalhe: a verificação é o status da tentativa mais recente da pessoa")
    void detalheComVerificacao() {
        Cliente cliente = conta(new Cliente(), "Ana", "ana@exemplo.com");
        semTotais(cliente);
        VerificacaoIdentidade maisRecente = new VerificacaoIdentidade();
        maisRecente.setStatus(StatusVerificacao.IN_REVIEW);
        when(verificacaoRepository.findFirstByUsuarioIdOrderByDataCriacaoDesc(cliente.getId()))
                .thenReturn(Optional.of(maisRecente));

        assertEquals(StatusVerificacao.IN_REVIEW, service.detalhar(cliente.getId()).verificacao());
    }

    @Test
    @DisplayName("Detalhe de conta bloqueada: situação BLOQUEADA, com os dados e o documento mascarado mantidos")
    void detalheDeBloqueada() {
        Cliente cliente = conta(new Cliente(), "Ana Souza", "ana@exemplo.com");
        cliente.setCpf("52998224725");
        cliente.setAtivo(false);
        semTotais(cliente);

        AdminUsuarioDetalheResponse detalhe = service.detalhar(cliente.getId());

        assertFalse(detalhe.ativo());
        assertEquals(SituacaoConta.BLOQUEADA, detalhe.situacao());
        assertEquals("***.982.247-**", detalhe.documento());
        assertEquals("ana@exemplo.com", detalhe.email());
    }

    @Test
    @DisplayName("Detalhe de conta excluída: situação EXCLUIDA e documento nulo, mesmo com valor na coluna do CPF")
    void detalheDeExcluida() {
        Cliente cliente = conta(new Cliente(), "Conta excluída", "provisorio");
        cliente.setEmail(Usuario.PREFIXO_EMAIL_CONTA_EXCLUIDA + cliente.getId());
        // Se fosse mascarado como CPF, mostraria "***.456.789-**"
        cliente.setCpf("12345678901");
        cliente.setAtivo(false);
        semTotais(cliente);

        AdminUsuarioDetalheResponse detalhe = service.detalhar(cliente.getId());

        assertFalse(detalhe.ativo());
        assertEquals(SituacaoConta.EXCLUIDA, detalhe.situacao());
        assertNull(detalhe.documento());
    }

    @Test
    @DisplayName("Detalhe: a resposta não leva o hash da senha nem o documento completo")
    void detalheSemSenhaNemDocumentoCompleto() {
        Empresa empresa = conta(new Empresa(), "Estúdio Bela", "bela@exemplo.com");
        empresa.setCnpj("11444777000161");
        empresa.setCpf("52998224725");
        semTotais(empresa);

        String resposta = service.detalhar(empresa.getId()).toString();

        assertFalse(resposta.contains(HASH));
        assertFalse(resposta.contains("11444777000161"));
        assertFalse(resposta.contains("52998224725"));
    }

    @Test
    @DisplayName("Detalhe: tipo de conta que o admin não conhece dá erro, em vez de sair com o tipo errado")
    void detalheDeTipoDesconhecido() {
        Usuario desconhecida = conta(new Usuario() { }, "Outra", "outra@exemplo.com");
        UUID id = desconhecida.getId();

        assertThrows(IllegalStateException.class, () -> service.detalhar(id));
    }

    // ---------- montagem dos dados de teste ----------

    private static Linha linha(boolean ativo, boolean excluida) {
        return new Linha(UUID.randomUUID(), "Ana", "ana@exemplo.com", TipoUsuario.CLIENTE, ativo, excluida, null,
                CRIADA_EM);
    }

    /** Conta ativa, com senha, que o repositório encontra pelo id. */
    private <T extends Usuario> T conta(T usuario, String nome, String email) {
        usuario.setId(UUID.randomUUID());
        usuario.setNome(nome);
        usuario.setEmail(email);
        usuario.setSenhaHash(HASH);
        usuario.setTelefone("62999990000");
        usuario.setAtivo(true);
        usuario.setDataCriacao(CRIADA_EM);
        when(usuarioRepository.findById(usuario.getId())).thenReturn(Optional.of(usuario));
        return usuario;
    }

    private void semTotais(Usuario usuario) {
        when(consultaRepository.totaisDe(usuario.getId())).thenReturn(new Totais(0, 0, 0));
    }

    private static Endereco endereco() {
        return new Endereco("74000000", "Rua A", "1", null, "Centro", "Goiânia", "GO");
    }
}
