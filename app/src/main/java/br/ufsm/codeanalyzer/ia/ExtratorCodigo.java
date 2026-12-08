package br.ufsm.codeanalyzer.ia;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extrai o código de uma resposta da IA. Os modelos costumam envolver o código em blocos
 * Markdown (```java ... ```) e, às vezes, acrescentam comentários antes ou depois.
 */
public final class ExtratorCodigo {

    private static final Pattern BLOCO = Pattern.compile("```[ \\t]*([\\w+#.-]*)[^\\n]*\\n(.*?)(?:\\n[ \\t]*```|\\z)", Pattern.DOTALL);

    private ExtratorCodigo() {
    }

    /**
     * Devolve o conteúdo do maior bloco de código da resposta. Sem blocos, devolve a
     * própria resposta sem espaços extras.
     */
    public static String extrair(String resposta) {
        if (resposta == null) {
            return "";
        }
        String texto = resposta.replace("\r\n", "\n").replace("﻿", "");
        Matcher m = BLOCO.matcher(texto);
        String maior = null;
        while (m.find()) {
            String bloco = m.group(2);
            if (maior == null || bloco.length() > maior.length()) {
                maior = bloco;
            }
        }
        String codigo = maior != null ? maior : texto;
        return codigo.strip() + "\n";
    }
}
