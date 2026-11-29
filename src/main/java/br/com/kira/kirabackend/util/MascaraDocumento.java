package br.com.kira.kirabackend.util;

import java.util.regex.Pattern;

/**
 * Esconde parte do CPF e do CNPJ antes de irem para a tela do admin (LGPD): o suficiente para conferir
 * com a pessoa, sem mostrar o documento inteiro. "529.982.247-25" vira "***.982.247-**".
 */
public final class MascaraDocumento {

    private static final Pattern PONTUACAO = Pattern.compile("[.\\-/\\s]");
    private static final Pattern CPF = Pattern.compile("\\d{11}");
    private static final Pattern CNPJ = Pattern.compile("\\d{14}");

    private MascaraDocumento() {
    }

    /**
     * Aceita o documento com ou sem pontuação, como o cadastro grava. Sem documento, ou com um valor que
     * não é CPF nem CNPJ, devolve null: é melhor não mostrar nada do que um valor sem máscara.
     */
    public static String mascarar(String documento) {
        if (documento == null) {
            return null;
        }
        String d = PONTUACAO.matcher(documento).replaceAll("");
        if (CPF.matcher(d).matches()) {
            return "***." + d.substring(3, 6) + "." + d.substring(6, 9) + "-**";
        }
        if (CNPJ.matcher(d).matches()) {
            return "**." + d.substring(2, 5) + "." + d.substring(5, 8) + "/" + d.substring(8, 12) + "-**";
        }
        return null;
    }
}
