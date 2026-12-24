package com.academy.ai;

/**
 * Provider-independent chat contract. Implementations must never log or expose
 * API credentials and must not fabricate responses when the provider fails.
 */
public interface AiChatClient {
    String chat(AiProviderConfiguration config, String apiKey, String systemPrompt, String userPrompt);
}
