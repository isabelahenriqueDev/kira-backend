package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.enums.TipoAvaliador;
import br.com.kira.kirabackend.dto.response.AdminAvaliacaoResponse;
import br.com.kira.kirabackend.dto.response.AdminContaRefResponse;
import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.repository.AdminAvaliacaoRepository;
import br.com.kira.kirabackend.repository.AdminAvaliacaoRepository.Filtro;
import br.com.kira.kirabackend.repository.AdminAvaliacaoRepository.Linha;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Avaliações vistas pelo admin")
class AdminAvaliacaoServiceTest {

    private static final Filtro SEM_FILTRO = new Filtro(null, null, null, null, null);

    @Mock
    private AdminAvaliacaoRepository repository;

    @InjectMocks
    private AdminAvaliacaoService service;

    private static Linha linha(TipoAvaliador tipoAvaliador, String comentario) {
        return new Linha(UUID.randomUUID(), 2, comentario, tipoAvaliador,
                UUID.randomUUID(), "Ana Souza", UUID.randomUUID(), "Estúdio Bela",
                UUID.randomUUID(), LocalDateTime.of(2026, 11, 28, 18, 0));
    }

    @Test
    @DisplayName("Sem filtros: conta e busca a página com o filtro vazio, e mais nada")
    void semFiltros() {
        when(repository.contar(SEM_FILTRO)).thenReturn(1L);
        when(repository.buscar(SEM_FILTRO, 0, 20)).thenReturn(List.of(linha(TipoAvaliador.CLIENTE, "Atrasou")));

        PaginaResponse<AdminAvaliacaoResponse> pagina = service.listar(null, null, null, null, null, 0, 20);

        assertEquals(1, pagina.itens().size());
        verify(repository).contar(SEM_FILTRO);
        verify(repository).buscar(SEM_FILTRO, 0, 20);
        // Duas consultas no total: nada é buscado por linha
        verifyNoMoreInteractions(repository);
    }

    @Test
    @DisplayName("Com filtros: o período vira [início 00:00, dia seguinte ao fim 00:00) e o resto passa igual")
    void comFiltros() {
        UUID usuarioId = UUID.randomUUID();
        Filtro esperado = new Filtro(TipoAvaliador.EMPRESA, 4,
                LocalDateTime.of(2026, 11, 1, 0, 0), LocalDateTime.of(2026, 12, 1, 0, 0), usuarioId);
        when(repository.contar(esperado)).thenReturn(7L);

        PaginaResponse<AdminAvaliacaoResponse> pagina = service.listar(TipoAvaliador.EMPRESA, 4,
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), usuarioId, 1, 5);

        verify(repository).buscar(esperado, 1, 5);
        assertEquals(1, pagina.pagina());
        assertEquals(5, pagina.tamanho());
        assertEquals(7, pagina.totalItens());
        assertEquals(2, pagina.totalPaginas());
    }

    @Test
    @DisplayName("Monta cada item com os dados da linha, e a cliente e o estúdio como referência (id e nome)")
    void montaOItem() {
        Linha linha = linha(TipoAvaliador.CLIENTE, "Atrasou meia hora");
        when(repository.contar(SEM_FILTRO)).thenReturn(1L);
        when(repository.buscar(SEM_FILTRO, 0, 20)).thenReturn(List.of(linha));

        AdminAvaliacaoResponse item = service.listar(null, null, null, null, null, 0, 20).itens().get(0);

        assertEquals(new AdminAvaliacaoResponse(
                linha.id(), 2, "Atrasou meia hora", TipoAvaliador.CLIENTE,
                new AdminContaRefResponse(linha.clienteId(), "Ana Souza"),
                new AdminContaRefResponse(linha.estudioId(), "Estúdio Bela"),
                linha.agendamentoId(), LocalDateTime.of(2026, 11, 28, 18, 0)), item);
    }

    @Test
    @DisplayName("Avaliação sem comentário: o campo vem nulo")
    void semComentario() {
        when(repository.contar(SEM_FILTRO)).thenReturn(1L);
        when(repository.buscar(SEM_FILTRO, 0, 20)).thenReturn(List.of(linha(TipoAvaliador.EMPRESA, null)));

        assertNull(service.listar(null, null, null, null, null, 0, 20).itens().get(0).comentario());
    }

    @Test
    @DisplayName("A ordem dos itens é a que veio do banco")
    void mantemAOrdem() {
        Linha primeira = linha(TipoAvaliador.CLIENTE, "a");
        Linha segunda = linha(TipoAvaliador.EMPRESA, "b");
        when(repository.contar(SEM_FILTRO)).thenReturn(2L);
        when(repository.buscar(SEM_FILTRO, 0, 20)).thenReturn(List.of(primeira, segunda));

        List<AdminAvaliacaoResponse> itens = service.listar(null, null, null, null, null, 0, 20).itens();

        assertEquals(List.of(primeira.id(), segunda.id()), itens.stream().map(AdminAvaliacaoResponse::id).toList());
    }

    @Test
    @DisplayName("Sem resultado: não busca a página e devolve zero páginas")
    void semResultado() {
        when(repository.contar(SEM_FILTRO)).thenReturn(0L);

        PaginaResponse<AdminAvaliacaoResponse> pagina = service.listar(null, null, null, null, null, 0, 20);

        assertEquals(new PaginaResponse<>(List.of(), 0, 20, 0, 0), pagina);
        verify(repository, never()).buscar(any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("Página além do fim: lista vazia com os totais de verdade, sem a segunda consulta")
    void paginaAlemDoFim() {
        when(repository.contar(SEM_FILTRO)).thenReturn(5L);

        PaginaResponse<AdminAvaliacaoResponse> pagina = service.listar(null, null, null, null, null, 3, 2);

        assertEquals(new PaginaResponse<>(List.of(), 3, 2, 5, 3), pagina);
        verify(repository, never()).buscar(any(), anyInt(), anyInt());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 6, -1, 50})
    @DisplayName("Nota fora de 1 a 5: recusada antes de consultar o banco")
    void notaForaDoLimite(int nota) {
        RegraDeNegocioException erro = assertThrows(RegraDeNegocioException.class,
                () -> service.listar(null, nota, null, null, null, 0, 20));

        assertEquals("A nota deve ser de 1 a 5", erro.getMessage());
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 5})
    @DisplayName("As notas dos limites (1 e 5) são aceitas e vão para o filtro")
    void notaNosLimites(int nota) {
        service.listar(null, nota, null, null, null, 0, 20);

        verify(repository).contar(new Filtro(null, nota, null, null, null));
    }

    @ParameterizedTest
    @CsvSource({"-1, 20", "0, 0", "0, 101"})
    @DisplayName("Página negativa ou tamanho fora de 1 a 100: recusado antes de consultar o banco")
    void paginaInvalida(int pagina, int tamanho) {
        assertThrows(RegraDeNegocioException.class,
                () -> service.listar(null, null, null, null, null, pagina, tamanho));

        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("Fim antes do início: recusado antes de consultar o banco, com a mensagem do painel da empresa")
    void periodoInvertido() {
        LocalDate inicio = LocalDate.of(2026, 11, 30);
        LocalDate fim = LocalDate.of(2026, 11, 1);

        RegraDeNegocioException erro = assertThrows(RegraDeNegocioException.class,
                () -> service.listar(null, null, inicio, fim, null, 0, 20));

        assertEquals("A data de fim deve ser igual ou posterior à data de início", erro.getMessage());
        verifyNoInteractions(repository);
    }
}
