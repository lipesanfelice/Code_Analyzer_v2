package org.example.web.dto;

/**
 * DTO para transportar a requisição de processamento de um arquivo ou projeto.
 */
public class ProcessamentoRequest {

    private String pathArquivo;
    private String linguagem;

    public ProcessamentoRequest() {
    }

    public ProcessamentoRequest(String pathArquivo) {
        this.pathArquivo = pathArquivo;
    }

    public ProcessamentoRequest(String pathArquivo, String linguagem) {
        this.pathArquivo = pathArquivo;
        this.linguagem = linguagem;
    }

    public String getPathArquivo() {
        return pathArquivo;
    }

    public void setPathArquivo(String pathArquivo) {
        this.pathArquivo = pathArquivo;
    }

    public String getLinguagem() {
        return linguagem;
    }

    public void setLinguagem(String linguagem) {
        this.linguagem = linguagem;
    }
}