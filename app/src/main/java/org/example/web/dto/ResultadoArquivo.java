package org.example.web.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Representa o resultado da análise de um arquivo de código fonte em qualquer linguagem.
 */
public class ResultadoArquivo {

    private String nomeArquivo;
    private String caminhoArquivo;
    private String linguagem; // ex: "java", "python", "javascript", "go"
    private String extensao;  // ex: ".java", ".py", ".js", ".go"
    private String conteudoOriginal;
    private String conteudoTestesGerados;
    private String analiseIa;
    private List<String> problemasDetectados = new ArrayList<>();

    public ResultadoArquivo() {
    }

    public ResultadoArquivo(String nomeArquivo, String caminhoArquivo, String linguagem, String extensao) {
        this.nomeArquivo = nomeArquivo;
        this.caminhoArquivo = caminhoArquivo;
        this.linguagem = linguagem;
        this.extensao = extensao;
    }

    // Getters e Setters

    public String getNomeArquivo() {
        return nomeArquivo;
    }

    public void setNomeArquivo(String nomeArquivo) {
        this.nomeArquivo = nomeArquivo;
    }

    public String getCaminhoArquivo() {
        return caminhoArquivo;
    }

    public void setCaminhoArquivo(String caminhoArquivo) {
        this.caminhoArquivo = caminhoArquivo;
    }

    public String getLinguagem() {
        return linguagem;
    }

    public void setLinguagem(String linguagem) {
        this.linguagem = linguagem;
    }

    public String getExtensao() {
        return extensao;
    }

    public void setExtensao(String extensao) {
        this.extensao = extensao;
    }

    public String getConteudoOriginal() {
        return conteudoOriginal;
    }

    public void setConteudoOriginal(String conteudoOriginal) {
        this.conteudoOriginal = conteudoOriginal;
    }

    public String getConteudoTestesGerados() {
        return conteudoTestesGerados;
    }

    public void setConteudoTestesGerados(String conteudoTestesGerados) {
        this.conteudoTestesGerados = conteudoTestesGerados;
    }

    public String getAnaliseIa() {
        return analiseIa;
    }

    public void setAnaliseIa(String analiseIa) {
        this.analiseIa = analiseIa;
    }

    public List<String> getProblemasDetectados() {
        return problemasDetectados;
    }

    public void setProblemasDetectados(List<String> problemasDetectados) {
        this.problemasDetectados = problemasDetectados;
    }

    public void adicionarProblema(String problema) {
        this.problemasDetectados.add(problema);
    }
}