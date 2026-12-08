package br.ufsm.codeanalyzer.entrada;

import br.ufsm.codeanalyzer.linguagem.Linguagem;

import java.util.Objects;

/**
 * Arquivo de código enviado pelo usuário.
 *
 * @param caminho   caminho relativo normalizado, sempre com "/" (ex.: "src/main/java/app/Conta.java")
 * @param linguagem linguagem detectada
 * @param conteudo  conteúdo textual do arquivo
 */
public record ArquivoFonte(String caminho, Linguagem linguagem, String conteudo) {

    public ArquivoFonte {
        Objects.requireNonNull(caminho, "caminho");
        Objects.requireNonNull(linguagem, "linguagem");
        Objects.requireNonNull(conteudo, "conteudo");
    }

    /** Nome do arquivo, sem diretórios. */
    public String nome() {
        int barra = caminho.lastIndexOf('/');
        return barra < 0 ? caminho : caminho.substring(barra + 1);
    }

    /** Nome do arquivo sem a extensão. */
    public String nomeSemExtensao() {
        String nome = nome();
        int ponto = nome.lastIndexOf('.');
        return ponto <= 0 ? nome : nome.substring(0, ponto);
    }

    /** Diretório relativo ("" quando está na raiz). */
    public String diretorio() {
        int barra = caminho.lastIndexOf('/');
        return barra < 0 ? "" : caminho.substring(0, barra);
    }
}
