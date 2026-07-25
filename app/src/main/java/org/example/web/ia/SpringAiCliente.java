package org.example.web.ia;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import java.util.List;

@Component
@Primary // Define esta implementação como a principal no Spring!
public class SpringAiCliente implements ClienteIa {

    private final ChatModel chatModel;

    public SpringAiCliente(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    @Override
    public String enviarPrompt(String systemPrompt, String userPrompt) {
        SystemMessage systemMessage = new SystemMessage(systemPrompt);
        UserMessage userMessage = new UserMessage(userPrompt);
        
        Prompt prompt = new Prompt(List.of(systemMessage, userMessage));
        return chatModel.call(prompt).getResult().getOutput().getContent();
    }

    @Override
    public String getProvedorName() {
        return "SpringAI-Generic-Provider";
    }
}