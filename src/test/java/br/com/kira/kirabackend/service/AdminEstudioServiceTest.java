package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.entity.Cliente;
import br.com.kira.kirabackend.domain.entity.DisponibilidadeEstudio;
import br.com.kira.kirabackend.domain.entity.Empresa;
import br.com.kira.kirabackend.domain.entity.Endereco;
import br.com.kira.kirabackend.domain.entity.Funcionaria;
import br.com.kira.kirabackend.domain.entity.Servico;
import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.domain.enums.CategoriaServico;
import br.com.kira.kirabackend.domain.enums.DiaSemana;
import br.com.kira.kirabackend.domain.enums.TipoAvaliador;
import br.com.kira.kirabackend.domain.enums.TipoEstabelecimento;
import br.com.kira.kirabackend.dto.response.AdminEstudioResponse;
import br.com.kira.kirabackend.exception.RecursoNaoEncontradoException;
import br.com.kira.kirabackend.repository.AvaliacaoRepository;
import br.com.kira.kirabackend.repository.DisponibilidadeEstudioRepository;
import br.com.kira.kirabackend.repository.FotoPortfolioRepository;
import br.com.kira.kirabackend.repository.FuncionariaRepository;
import br.com.kira.kirabackend.repository.ServicoRepository;
import br.com.kira.kirabackend.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Dados do estúdio vistos pelo admin")
class AdminEstudioServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private ServicoRepository servicoRepository;

    @Mock
    private FuncionariaRepository funcionariaRepository;

    @Mock
    private DisponibilidadeEstudioRepository disponibilidadeRepository;

    @Mock
    private AvaliacaoRepository avaliacaoRepository;

    @Mock
    private FotoPortfolioRepository fotoPortfolioRepository;

    @InjectMocks
    private AdminEstudioService service;

    private Empresa estudio;
    private UUID id;

    @BeforeEach
    void setUp() {
        id = UUID.randomUUID();
        estudio = new Empresa();
        estudio.setId(id);
        estudio.setNome("Estúdio Bela");
        estudio.setTipoEstabelecimento(TipoEstabelecimento.ESTABELECIMENTO);
        estudio.setDescricao("Cortes e escovas");
        estudio.setEspecialidades("Cabelo, Unhas");
        estudio.setEndereco(new Endereco("74000000", "Rua A", "1", null, "Centro", "Goiânia", "GO"));
        estudio.setAtivo(true);
    }

    private void existe(Usuario conta) {
        when(usuarioRepository.findById(conta.getId())).thenReturn(Optional.of(conta));
    }

    private static Servico servico(String nome, CategoriaServico categoria, boolean ativo) {
        Servico servico = new Servico();
        servico.setId(UUID.randomUUID());
        servico.setNome(nome);
        servico.setCategoria(categoria);
        servico.setPreco(new BigDecimal("80.00"));
        servico.setDuracaoMinutos(60);
        servico.setAtivo(ativo);
        return servico;
    }

    private static Funcionaria funcionaria(String nome, boolean ativo) {
        Funcionaria funcionaria = new Funcionaria();
        funcionaria.setId(UUID.randomUUID());
        funcionaria.setNome(nome);
        funcionaria.setAtivo(ativo);
        funcionaria.setComissaoPercentual(new BigDecimal("30.00"));
        return funcionaria;
    }

    private static DisponibilidadeEstudio horario(DiaSemana dia, int abre, int fecha) {
        DisponibilidadeEstudio horario = new DisponibilidadeEstudio();
        horario.setId(UUID.randomUUID());
        horario.setDiaSemana(dia);
        horario.setHoraInicio(LocalTime.of(abre, 0));
        horario.setHoraFim(LocalTime.of(fecha, 0));
        return horario;
    }

    @Test
    @DisplayName("Conta que não existe: 404 sem consultar mais nada")
    void naoExiste() {
        when(usuarioRepository.findById(id)).thenReturn(Optional.empty());

        RecursoNaoEncontradoException erro = assertThrows(RecursoNaoEncontradoException.class,
                () -> service.buscar(id));

        assertEquals("Estúdio não encontrado", erro.getMessage());
        verifyNoInteractions(servicoRepository, funcionariaRepository, disponibilidadeRepository,
                avaliacaoRepository, fotoPortfolioRepository);
    }

    @Test
    @DisplayName("Id de cliente: 404, porque a conta não é um estúdio")
    void idDeCliente() {
        Cliente cliente = new Cliente();
        cliente.setId(id);
        existe(cliente);

        assertThrows(RecursoNaoEncontradoException.class, () -> service.buscar(id));

        verify(servicoRepository, never()).findByEmpresaId(any());
    }

    @Test
    @DisplayName("Id de admin: 404, porque a conta não é um estúdio")
    void idDeAdmin() {
        Admin admin = new Admin();
        admin.setId(id);
        existe(admin);

        assertThrows(RecursoNaoEncontradoException.class, () -> service.buscar(id));
    }

    @Test
    @DisplayName("Traz os dados do estúdio, e do endereço só a cidade e o estado")
    void dadosDoEstudio() {
        existe(estudio);

        AdminEstudioResponse resposta = service.buscar(id);

        assertEquals(id, resposta.id());
        assertEquals("Estúdio Bela", resposta.nome());
        assertEquals(TipoEstabelecimento.ESTABELECIMENTO, resposta.tipoEstabelecimento());
        assertEquals("Cortes e escovas", resposta.descricao());
        assertEquals("Cabelo, Unhas", resposta.especialidades());
        assertEquals("Goiânia", resposta.cidade());
        assertEquals("GO", resposta.estado());
    }

    @Test
    @DisplayName("Estúdio sem endereço: cidade e estado nulos, sem erro")
    void semEndereco() {
        estudio.setEndereco(null);
        existe(estudio);

        AdminEstudioResponse resposta = service.buscar(id);

        assertNull(resposta.cidade());
        assertNull(resposta.estado());
    }

    @Test
    @DisplayName("Nota e total vêm só das avaliações feitas por clientes, e as fotos, da contagem do portfólio")
    void notaTotalEFotos() {
        existe(estudio);
        when(avaliacaoRepository.calcularMediaAvaliacaoEmpresa(id)).thenReturn(4.6);
        when(avaliacaoRepository.countByEmpresaIdAndTipoAvaliador(id, TipoAvaliador.CLIENTE)).thenReturn(9L);
        when(fotoPortfolioRepository.countByEmpresaId(id)).thenReturn(12L);

        AdminEstudioResponse resposta = service.buscar(id);

        assertEquals(4.6, resposta.notaMedia());
        assertEquals(9, resposta.totalAvaliacoes());
        assertEquals(12, resposta.fotosPortfolio());
        verify(avaliacaoRepository, never()).countByEmpresaIdAndTipoAvaliador(id, TipoAvaliador.EMPRESA);
    }

    @Test
    @DisplayName("Sem avaliações de clientes: nota nula e total zero")
    void semAvaliacoes() {
        existe(estudio);
        when(avaliacaoRepository.calcularMediaAvaliacaoEmpresa(id)).thenReturn(null);

        AdminEstudioResponse resposta = service.buscar(id);

        assertNull(resposta.notaMedia());
        assertEquals(0, resposta.totalAvaliacoes());
    }

    @Test
    @DisplayName("Estúdio sem serviços, funcionárias, horários e fotos: listas vazias e zero fotos")
    void estudioVazio() {
        existe(estudio);

        AdminEstudioResponse resposta = service.buscar(id);

        assertEquals(List.of(), resposta.servicos());
        assertEquals(List.of(), resposta.funcionarias());
        assertEquals(List.of(), resposta.horarios());
        assertEquals(0, resposta.fotosPortfolio());
    }

    @Test
    @DisplayName("Serviços: ativos e inativos, em ordem de nome sem depender de acento nem de maiúscula")
    void servicosEmOrdem() {
        existe(estudio);
        when(servicoRepository.findByEmpresaId(id)).thenReturn(List.of(
                servico("Escova", CategoriaServico.CABELO, false),
                servico("alisamento", CategoriaServico.CABELO, true),
                servico("Água de cheiro", CategoriaServico.OUTRO, true),
                servico("Corte feminino", CategoriaServico.CABELO, true)));

        List<AdminEstudioResponse.Servico> servicos = service.buscar(id).servicos();

        assertEquals(List.of("Água de cheiro", "alisamento", "Corte feminino", "Escova"),
                servicos.stream().map(AdminEstudioResponse.Servico::nome).toList());
        assertEquals(List.of(true, true, true, false),
                servicos.stream().map(AdminEstudioResponse.Servico::ativo).toList());
    }

    @Test
    @DisplayName("Serviço: leva id, nome, categoria, preço, duração e situação")
    void dadosDoServico() {
        Servico corte = servico("Corte feminino", CategoriaServico.CABELO, true);
        existe(estudio);
        when(servicoRepository.findByEmpresaId(id)).thenReturn(List.of(corte));

        assertEquals(List.of(new AdminEstudioResponse.Servico(
                        corte.getId(), "Corte feminino", CategoriaServico.CABELO, new BigDecimal("80.00"), 60, true)),
                service.buscar(id).servicos());
    }

    @Test
    @DisplayName("Serviço antigo, sem categoria gravada: a categoria é deduzida pelo nome, como na vitrine")
    void categoriaDeduzida() {
        existe(estudio);
        when(servicoRepository.findByEmpresaId(id)).thenReturn(List.of(servico("Manicure", null, true)));

        assertEquals(CategoriaServico.UNHAS, service.buscar(id).servicos().get(0).categoria());
    }

    @Test
    @DisplayName("Serviços com o mesmo nome: a ordem entre eles é sempre a do id")
    void mesmoNomeOrdenaPeloId() {
        Servico um = servico("Corte", CategoriaServico.CABELO, true);
        Servico outro = servico("Corte", CategoriaServico.CABELO, false);
        List<UUID> esperada = um.getId().compareTo(outro.getId()) < 0
                ? List.of(um.getId(), outro.getId())
                : List.of(outro.getId(), um.getId());
        existe(estudio);
        when(servicoRepository.findByEmpresaId(id)).thenReturn(List.of(um, outro), List.of(outro, um));

        List<UUID> primeiraVez = service.buscar(id).servicos().stream().map(AdminEstudioResponse.Servico::id).toList();
        List<UUID> segundaVez = service.buscar(id).servicos().stream().map(AdminEstudioResponse.Servico::id).toList();

        assertEquals(esperada, primeiraVez);
        assertEquals(esperada, segundaVez);
    }

    @Test
    @DisplayName("Funcionárias: ativas e inativas, em ordem de nome, só com id, nome e situação")
    void funcionariasEmOrdem() {
        Funcionaria zuleica = funcionaria("Zuleica", false);
        Funcionaria bia = funcionaria("bia", true);
        Funcionaria agata = funcionaria("Ágata", true);
        existe(estudio);
        when(funcionariaRepository.findByEmpresaId(id)).thenReturn(List.of(zuleica, bia, agata));

        assertEquals(List.of(
                        new AdminEstudioResponse.Funcionaria(agata.getId(), "Ágata", true),
                        new AdminEstudioResponse.Funcionaria(bia.getId(), "bia", true),
                        new AdminEstudioResponse.Funcionaria(zuleica.getId(), "Zuleica", false)),
                service.buscar(id).funcionarias());
    }

    @Test
    @DisplayName("Horários: na ordem da semana, de domingo a sábado, com abertura e fechamento")
    void horariosNaOrdemDaSemana() {
        existe(estudio);
        when(disponibilidadeRepository.findByEmpresaId(id)).thenReturn(List.of(
                horario(DiaSemana.SABADO, 9, 13),
                horario(DiaSemana.SEGUNDA, 9, 18),
                horario(DiaSemana.DOMINGO, 10, 14),
                horario(DiaSemana.QUARTA, 8, 20)));

        assertEquals(List.of(
                        new AdminEstudioResponse.Horario(DiaSemana.DOMINGO, LocalTime.of(10, 0), LocalTime.of(14, 0)),
                        new AdminEstudioResponse.Horario(DiaSemana.SEGUNDA, LocalTime.of(9, 0), LocalTime.of(18, 0)),
                        new AdminEstudioResponse.Horario(DiaSemana.QUARTA, LocalTime.of(8, 0), LocalTime.of(20, 0)),
                        new AdminEstudioResponse.Horario(DiaSemana.SABADO, LocalTime.of(9, 0), LocalTime.of(13, 0))),
                service.buscar(id).horarios());
    }

    @Test
    @DisplayName("Estúdio excluído responde com o que restou: nome trocado, sem endereço, serviços e funcionárias inativos")
    void estudioExcluido() {
        estudio.setNome(ExclusaoContaService.NOME_CONTA_EXCLUIDA);
        estudio.setEmail(Usuario.PREFIXO_EMAIL_CONTA_EXCLUIDA + id);
        estudio.setAtivo(false);
        estudio.setDescricao(null);
        estudio.setEspecialidades(null);
        estudio.setEndereco(null);
        existe(estudio);
        when(servicoRepository.findByEmpresaId(id)).thenReturn(List.of(servico("Corte", CategoriaServico.CABELO, false)));
        when(funcionariaRepository.findByEmpresaId(id)).thenReturn(List.of(funcionaria("Bia", false)));

        AdminEstudioResponse resposta = service.buscar(id);

        assertEquals("Conta excluída", resposta.nome());
        assertNull(resposta.descricao());
        assertNull(resposta.cidade());
        assertEquals(List.of(false), resposta.servicos().stream().map(AdminEstudioResponse.Servico::ativo).toList());
        assertEquals(List.of(false),
                resposta.funcionarias().stream().map(AdminEstudioResponse.Funcionaria::ativo).toList());
    }
}
