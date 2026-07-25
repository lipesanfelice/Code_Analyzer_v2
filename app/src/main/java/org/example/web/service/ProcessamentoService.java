package org.example.web.service;

import java.io.File;
import org.example.util.LeitorCodigo;
import org.example.util.Prompts;
import org.example.web.dto.ProcessamentoRequest;
import org.example.web.dto.ResultadoArquivo;
import org.example.web.dto.ResultadoProcessamento;
import org.example.web.ia.ClienteIa;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class ProcessamentoService {

    private final ClienteIa clienteIa;
    private final GeradorTestesService geradorTestesService;
    private final SseNotificationService sseNotificationService;

    public ProcessamentoService(ClienteIa clienteIa, 
                                GeradorTestesService geradorTestesService,
                                SseNotificationService sseNotificationService) {
        this.clienteIa = clienteIa;
        this.geradorTestesService = geradorTestesService;
        this.sseNotificationService = sseNotificationService;
    }

    /**
     * Executa a análise e o Auto-healing de forma totalmente assíncrona em background.
     */
    @Async
    public void processarAnaliseAssincrona(String processamentoId, ProcessamentoRequest request) {
        try {
            String caminhoArquivo = request.getPathArquivo();

            // Passo 1: Leitura do código e detecção da linguagem
            sseNotificationService.enviarNotificacao(processamentoId, "Identificando linguagem e lendo arquivo...", null);
            String codigoFonte = LeitorCodigo.lerArquivo(caminhoArquivo);
            String linguagem = LeitorCodigo.detectarLinguagem(caminhoArquivo);
            String extensao = LeitorCodigo.obterExtensao(caminhoArquivo);

            File arquivo = new File(caminhoArquivo);
            String diretorioProjeto = arquivo.getParent();

            ResultadoArquivo resultadoArquivo = new ResultadoArquivo(
                arquivo.getName(),
                caminhoArquivo,
                linguagem,
                extensao
            );
            resultadoArquivo.setConteudoOriginal(codigoFonte);

            // Passo 2: Análise Semântica via IA
            sseNotificationService.enviarNotificacao(processamentoId, "Analisando débitos técnicos e qualidade com IA (" + linguagem + ")...", null);
            String promptSistemaAnalise = Prompts.obterPromptSistemaAnalise(linguagem);
            String promptUsuarioAnalise = String.format("Analise o seguinte arquivo de código fonte em %s:\n\n%s", linguagem, codigoFonte);
            
            String analiseIa = clienteIa.enviarPrompt(promptSistemaAnalise, promptUsuarioAnalise);
            resultadoArquivo.setAnaliseIa(analiseIa);

            // Passo 3: Geração e Auto-healing de Testes
            sseNotificationService.enviarNotificacao(processamentoId, "Iniciando geração de testes e loop de Auto-healing...", null);
            String testesGeradosEAutoCurados = geradorTestesService.gerarEAutoCurarTestes(
                codigoFonte, 
                linguagem, 
                diretorioProjeto
            );
            resultadoArquivo.setConteudoTestesGerados(testesGeradosEAutoCurados);

            // Passo 4: Finalização
            ResultadoProcessamento resultadoProcessamento = new ResultadoProcessamento();
            resultadoProcessamento.setSucesso(true);
            resultadoProcessamento.setMensagem("Análise e Auto-healing concluídos com sucesso para: " + linguagem);
            resultadoProcessamento.getArquivosProcessados().add(resultadoArquivo);

            sseNotificationService.finalizarConexao(processamentoId, resultadoProcessamento);

        } catch (Exception e) {
            sseNotificationService.enviarNotificacao(processamentoId, "Erro no processamento: " + e.getMessage(), null);
        }
    }
}