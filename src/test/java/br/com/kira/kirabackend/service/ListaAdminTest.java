package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.service.ListaAdmin.Periodo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Página e período das listas do admin")
class ListaAdminTest {

    private static final LocalDate DIA = LocalDate.of(2026, 3, 10);

    @Test
    @DisplayName("Página negativa é recusada")
    void paginaNegativa() {
        RegraDeNegocioException erro = assertThrows(RegraDeNegocioException.class,
                () -> ListaAdmin.validarPagina(-1, 20));

        assertEquals("A página não pode ser negativa", erro.getMessage());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -5, 101, Integer.MAX_VALUE})
    @DisplayName("Tamanho fora de 1 a 100 é recusado")
    void tamanhoForaDoLimite(int tamanho) {
        RegraDeNegocioException erro = assertThrows(RegraDeNegocioException.class,
                () -> ListaAdmin.validarPagina(0, tamanho));

        assertEquals("O tamanho da página deve ser de 1 a 100", erro.getMessage());
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "0, 100", "7, 20"})
    @DisplayName("Os limites da página são aceitos: página 0 e tamanhos 1 e 100")
    void limitesAceitos(int pagina, int tamanho) {
        assertDoesNotThrow(() -> ListaAdmin.validarPagina(pagina, tamanho));
    }

    @Test
    @DisplayName("Sem datas, o período fica aberto dos dois lados")
    void semDatas() {
        assertEquals(new Periodo(null, null), ListaAdmin.periodo(null, null));
    }

    @Test
    @DisplayName("Só com o início: começa na meia-noite do dia e não tem fim")
    void soInicio() {
        Periodo periodo = ListaAdmin.periodo(DIA, null);

        assertEquals(LocalDateTime.of(2026, 3, 10, 0, 0), periodo.inicio());
        assertNull(periodo.fim());
    }

    @Test
    @DisplayName("Só com o fim: o dia entra inteiro, até a meia-noite seguinte (que fica de fora)")
    void soFim() {
        Periodo periodo = ListaAdmin.periodo(null, DIA);

        assertNull(periodo.inicio());
        assertEquals(LocalDateTime.of(2026, 3, 11, 0, 0), periodo.fim());
    }

    @Test
    @DisplayName("Início e fim no mesmo dia valem: é o dia inteiro")
    void mesmoDia() {
        assertEquals(
                new Periodo(LocalDateTime.of(2026, 3, 10, 0, 0), LocalDateTime.of(2026, 3, 11, 0, 0)),
                ListaAdmin.periodo(DIA, DIA));
    }

    @Test
    @DisplayName("Fim antes do início é recusado com a mesma mensagem do painel da empresa")
    void periodoInvertido() {
        LocalDate vespera = DIA.minusDays(1);

        RegraDeNegocioException erro = assertThrows(RegraDeNegocioException.class,
                () -> ListaAdmin.periodo(DIA, vespera));

        assertEquals("A data de fim deve ser igual ou posterior à data de início", erro.getMessage());
    }

    @Test
    @DisplayName("Ano fora de 1 a 9999 é recusado, no início ou no fim, em vez de virar erro interno")
    void anoForaDoCalendario() {
        LocalDate depoisDoLimite = LocalDate.of(10000, 1, 1);
        LocalDate antesDoLimite = LocalDate.of(0, 12, 31);

        assertThrows(RegraDeNegocioException.class, () -> ListaAdmin.periodo(depoisDoLimite, null));
        assertThrows(RegraDeNegocioException.class, () -> ListaAdmin.periodo(null, depoisDoLimite));
        assertThrows(RegraDeNegocioException.class, () -> ListaAdmin.periodo(antesDoLimite, null));
        assertThrows(RegraDeNegocioException.class, () -> ListaAdmin.periodo(null, LocalDate.MAX));
    }

    @Test
    @DisplayName("O último dia aceito (31/12/9999) não estoura ao somar o dia do fim")
    void ultimoDiaAceito() {
        Periodo periodo = ListaAdmin.periodo(LocalDate.of(1, 1, 1), LocalDate.of(9999, 12, 31));

        assertEquals(LocalDateTime.of(1, 1, 1, 0, 0), periodo.inicio());
        assertEquals(LocalDateTime.of(10000, 1, 1, 0, 0), periodo.fim());
    }

    @Test
    @DisplayName("Há itens só quando a página começa antes do total")
    void temItens() {
        assertFalse(ListaAdmin.temItens(0, 0, 20), "lista vazia");
        assertTrue(ListaAdmin.temItens(1, 0, 20), "primeira página com um item");
        assertTrue(ListaAdmin.temItens(41, 2, 20), "última página, com o resto");
        assertFalse(ListaAdmin.temItens(40, 2, 20), "página logo depois do fim");
        // Página enorme: a conta é feita em long, sem dar a volta
        assertFalse(ListaAdmin.temItens(1_000, Integer.MAX_VALUE, 100), "página muito além do fim");
    }

    @ParameterizedTest
    @CsvSource({"0, 20, 0", "1, 20, 1", "20, 20, 1", "21, 20, 2", "41, 20, 3", "5, 1, 5"})
    @DisplayName("O total de páginas arredonda para cima")
    void totalDePaginas(long total, int tamanho, int paginasEsperadas) {
        PaginaResponse<String> pagina = ListaAdmin.pagina(List.of("a"), 0, tamanho, total);

        assertEquals(paginasEsperadas, pagina.totalPaginas());
    }

    @Test
    @DisplayName("A resposta leva os itens, a página pedida, o tamanho e o total")
    void montaAPagina() {
        PaginaResponse<String> pagina = ListaAdmin.pagina(List.of("a", "b"), 3, 2, 8);

        assertEquals(new PaginaResponse<>(List.of("a", "b"), 3, 2, 8, 4), pagina);
    }
}
