package cn.edu.zjut.backend.ai.service;

import cn.edu.zjut.backend.exception.BizException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class AiChatService {

    private final ChatClient chatClient;

    public AiChatService(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
    }

    public String generateText(String systemPrompt, String userPrompt) {
        if (!StringUtils.hasText(systemPrompt) || !StringUtils.hasText(userPrompt)) {
            throw new BizException(400, "System prompt 和 user prompt 不能为空");
        }

        try {
            String content = chatClient.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .content();
            if (!StringUtils.hasText(content)) {
                throw new BizException(502, "AI 模型未返回有效内容");
            }
            return content.strip();
        } catch (BizException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new BizException(502, "AI 模型调用失败", exception);
        }
    }
}