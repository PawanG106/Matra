package com.matra;

import com.matra.ai.AiProviderRouter;
import com.matra.ai.AiProviderType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.ai.provider=gemini")
class AiProviderConfigIntegrationTest {

    @Autowired
    private AiProviderRouter aiProviderRouter;

    @Test
    void springAiProviderPropertyRoutesToGemini() {
        assertThat(aiProviderRouter.getActiveProvider()).isEqualTo(AiProviderType.GEMINI);
        assertThat(aiProviderRouter.getActiveModelName()).isNotBlank();
    }
}
