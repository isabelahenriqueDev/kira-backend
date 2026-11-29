package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** O que as listas de agendamentos e de avaliações do admin têm em comum: a página e o período. */
final class ListaAdmin {

    private static final int TAMANHO_MAXIMO = 100;
    // Ano fora disto só chega por engano. Nos extremos, somar um dia ao fim estoura e o Postgres recusa a data
    private static final int ANO_MINIMO = 1;
    private static final int ANO_MAXIMO = 9999;

    /** Período [inicio, fim) pronto para a consulta. Lado nulo fica aberto. */
    record Periodo(LocalDateTime inicio, LocalDateTime fim) {}

    private ListaAdmin() {
    }

    static void validarPagina(int pagina, int tamanho) {
        if (pagina < 0) {
            throw new RegraDeNegocioException("A página não pode ser negativa");
        }
        if (tamanho < 1 || tamanho > TAMANHO_MAXIMO) {
            throw new RegraDeNegocioException("O tamanho da página deve ser de 1 a " + TAMANHO_MAXIMO);
        }
    }

    /** As duas datas são opcionais; com as duas, o fim não pode vir antes do início. O dia do fim entra inteiro. */
    static Periodo periodo(LocalDate dataInicio, LocalDate dataFim) {
        if (foraDoCalendario(dataInicio) || foraDoCalendario(dataFim)) {
            throw new RegraDeNegocioException("As datas devem estar entre os anos " + ANO_MINIMO + " e " + ANO_MAXIMO);
        }
        if (dataInicio != null && dataFim != null && dataFim.isBefore(dataInicio)) {
            throw new RegraDeNegocioException("A data de fim deve ser igual ou posterior à data de início");
        }
        // A meia-noite seguinte ao último dia fica de fora: ela é do dia seguinte
        return new Periodo(
                dataInicio == null ? null : dataInicio.atStartOfDay(),
                dataFim == null ? null : dataFim.plusDays(1).atStartOfDay());
    }

    /** Página além do fim (ou lista vazia) não precisa da segunda consulta. */
    static boolean temItens(long total, int pagina, int tamanho) {
        return (long) pagina * tamanho < total;
    }

    static <T> PaginaResponse<T> pagina(List<T> itens, int pagina, int tamanho, long total) {
        int paginas = (int) Math.ceil((double) total / tamanho);
        return new PaginaResponse<>(itens, pagina, tamanho, total, paginas);
    }

    private static boolean foraDoCalendario(LocalDate data) {
        return data != null && (data.getYear() < ANO_MINIMO || data.getYear() > ANO_MAXIMO);
    }
}
