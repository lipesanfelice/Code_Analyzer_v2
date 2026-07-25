package org.example.web.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * DTO para consolidar o resultado do processamento de um ou mais arquivos.
 */
public class ResultadoProcessamento {

    private boolean sucesso;
    private String mensagem;
    private List<ResultadoArquivo> arquivosProcessados = new ArrayList<>();

    public ResultadoProcessamento() {
    }

    public ResultadoProcessamento(boolean sucesso, String mensagem) {
        this.sucesso = sucesso;
        this.mensagem = mensagem;
    }

    public boolean isSucesso() {
        return sucesso;
    }

    public void setSucesso(boolean sucesso) {
        this.sucesso = sucesso;
    }

    public String getMensagem() {
        return mensagem;
    }

    public void setMensagem(String mensagem) {
        this.mensagem = mensagem;
    }

    public List<ResultadoArquivo> getArquivosProcessados() {
        return arquivosProcessados;
    }

    public void setArquivosProcessados(List<ResultadoArquivo> arquivosProcessados) {
        this.arquivosProcessados = arquivosProcessados;
    }

    public void adicionarArquivoProcessado(ResultadoArquivo arquivo) {
        this.arquivosProcessados.add(arquivo);
    }
}