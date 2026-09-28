package com.matra.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.bedrock.converse.BedrockProxyChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;

import java.util.EnumMap;
import java.util.Map;

/**
 * Lazily constructs and routes structured LLM calls to the configured AI provider
 * ({@code ollama}, {@code gemini}, {@code bedrock}, or {@code openai}) so startup
 * succeeds in {@code dev} without requiring cloud API keys or AWS credentials.
 */
@Service
public class AiProviderRouter {

    private static final Logger log = LoggerFactory.getLogger(AiProviderRouter.class);

    private final AiProviderProperties properties;
    private final ObjectMapper objectMapper;
    private final Map<AiProviderType, ChatModel> modelCache = new EnumMap<>(AiProviderType.class);

    public AiProviderRouter(AiProviderProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    void logActiveProvider() {
        AiProviderType active = getActiveProvider();
        log.info("AiProviderRouter initialized -> activeProvider={}, model={}", active, getActiveModelName(active));
    }

    public AiProviderType getActiveProvider() {
        return properties.getProvider() != null ? properties.getProvider() : AiProviderType.OLLAMA;
    }

    public String getActiveModelName() {
        return getActiveModelName(getActiveProvider());
    }

    private String getActiveModelName(AiProviderType provider) {
        return switch (provider) {
            case OLLAMA -> properties.getOllama().getChatModel();
            case GEMINI -> properties.getGemini().getChatModel();
            case BEDROCK -> properties.getBedrock().getChatModel();
            case OPENAI -> properties.getOpenai().getChatModel();
        };
    }

    public <T> T callStructured(String systemPrompt, String userPrompt, Class<T> responseType) {
        AiProviderType provider = getActiveProvider();
        try {
            ChatModel chatModel = getOrCreateChatModel(provider);
            BeanOutputConverter<T> outputConverter = new BeanOutputConverter<>(responseType, objectMapper);

            String rawResponse = ChatClient.create(chatModel)
                    .prompt()
                    .system(systemPrompt + "\n\n" + outputConverter.getFormat())
                    .user(userPrompt)
                    .call()
                    .content();

            if (!StringUtils.hasText(rawResponse)) {
                throw new AiProviderException("AI provider " + provider + " returned an empty response");
            }

            T parsed = outputConverter.convert(rawResponse);
            if (parsed == null) {
                throw new AiProviderException("AI provider " + provider + " returned an unparseable response");
            }
            return parsed;
        } catch (AiProviderException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AiProviderException("AI provider " + provider + " failed: " + ex.getMessage(), ex);
        }
    }

    private synchronized ChatModel getOrCreateChatModel(AiProviderType provider) {
        return modelCache.computeIfAbsent(provider, this::buildChatModel);
    }

    private ChatModel buildChatModel(AiProviderType provider) {
        return switch (provider) {
            case OLLAMA -> buildOllamaChatModel();
            case GEMINI -> buildGeminiChatModel();
            case BEDROCK -> buildBedrockChatModel();
            case OPENAI -> buildOpenAiChatModel();
        };
    }

    private ChatModel buildOllamaChatModel() {
        AiProviderProperties.OllamaProperties cfg = properties.getOllama();
        OllamaApi api = OllamaApi.builder()
                .baseUrl(cfg.getBaseUrl())
                .build();
        OllamaOptions options = OllamaOptions.builder()
                .model(cfg.getChatModel())
                .temperature(0.2)
                .build();
        return OllamaChatModel.builder()
                .ollamaApi(api)
                .defaultOptions(options)
                .build();
    }

    private ChatModel buildGeminiChatModel() {
        AiProviderProperties.GeminiProperties cfg = properties.getGemini();
        if (!StringUtils.hasText(cfg.getApiKey())) {
            throw new AiProviderException("GEMINI_API_KEY must be configured when SPRING_AI_PROVIDER=gemini");
        }
        String normalizedBaseUrl = cfg.getBaseUrl().endsWith("/")
                ? cfg.getBaseUrl().substring(0, cfg.getBaseUrl().length() - 1)
                : cfg.getBaseUrl();

        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(normalizedBaseUrl)
                .completionsPath("/chat/completions")
                .apiKey(cfg.getApiKey())
                .build();
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(cfg.getChatModel())
                .temperature(0.2)
                .build();
        return OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(options)
                .build();
    }

    private ChatModel buildBedrockChatModel() {
        AiProviderProperties.BedrockProperties cfg = properties.getBedrock();
        AwsCredentialsProvider credentialsProvider = (StringUtils.hasText(cfg.getAccessKeyId())
                && StringUtils.hasText(cfg.getSecretAccessKey()))
                ? StaticCredentialsProvider.create(AwsBasicCredentials.create(cfg.getAccessKeyId(), cfg.getSecretAccessKey()))
                : DefaultCredentialsProvider.create();

        ToolCallingChatOptions options = ToolCallingChatOptions.builder()
                .model(cfg.getChatModel())
                .temperature(0.2)
                .build();

        return BedrockProxyChatModel.builder()
                .region(Region.of(cfg.getRegion()))
                .credentialsProvider(credentialsProvider)
                .defaultOptions(options)
                .build();
    }

    private ChatModel buildOpenAiChatModel() {
        AiProviderProperties.OpenAiProperties cfg = properties.getOpenai();
        if (!StringUtils.hasText(cfg.getApiKey())) {
            throw new AiProviderException("OPENAI_API_KEY must be configured when SPRING_AI_PROVIDER=openai");
        }
        OpenAiApi api = OpenAiApi.builder()
                .apiKey(cfg.getApiKey())
                .build();
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(cfg.getChatModel())
                .temperature(0.2)
                .build();
        return OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(options)
                .build();
    }
}
