package com.myinterview.service;

import com.myinterview.repository.LlmCredentialMapper;
import com.myinterview.security.SecretCryptoService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class LlmCredentialServiceTest {
    @Test
    void savesEncryptedTokenAndReturnsOnlyLastFourCharacters() {
        LlmCredentialMapper mapper = mock(LlmCredentialMapper.class);
        SecretCryptoService crypto = new SecretCryptoService("test-encryption-key");
        LlmCredentialService service = new LlmCredentialService(mapper, crypto, "api.deepseek.com");
        doAnswer(invocation -> {
            LlmCredentialMapper.Row input = invocation.getArgument(0);
            input.setId(1L);
            return 1;
        }).when(mapper).upsert(any(LlmCredentialMapper.Row.class));
        when(mapper.findByIdAndUser(1L, 7L)).thenAnswer(invocation -> {
            LlmCredentialMapper.Row row = new LlmCredentialMapper.Row();
            row.setId(1L);
            row.setUserId(7L);
            row.setProvider("DEEPSEEK");
            row.setBaseUrl("https://api.deepseek.com");
            row.setModelName("deepseek-chat");
            row.setTokenCiphertext(crypto.encrypt("sk-test-token"));
            row.setTokenLast4("oken");
            row.setStatus("NOT_TESTED");
            return row;
        });

        service.upsert(7L, "deepseek", "https://api.deepseek.com/", "deepseek-chat", "sk-test-token");

        verify(mapper).upsert(any(LlmCredentialMapper.Row.class));
        LlmCredentialMapper.Row saved = new LlmCredentialMapper.Row();
        saved.setTokenCiphertext(crypto.encrypt("sk-test-token"));
        saved.setTokenLast4("oken");
        saved.setId(1L);
        saved.setUserId(7L);
        saved.setProvider("DEEPSEEK");
        saved.setBaseUrl("https://api.deepseek.com");
        saved.setModelName("deepseek-chat");
        saved.setStatus("NOT_TESTED");
        when(mapper.findByIdAndUser(1L, 7L)).thenReturn(saved);
        var result = service.require(7L, 1L);
        assertEquals("oken", result.tokenLast4());
        assertNull(result.lastError());
    }

    @Test
    void rejectsUnsupportedProvider() {
        LlmCredentialService service = new LlmCredentialService(mock(LlmCredentialMapper.class),
                new SecretCryptoService("test-encryption-key"), "api.deepseek.com");
        assertThrows(IllegalArgumentException.class,
                () -> service.unsavedConfig("unknown", "https://example.com", "model", "abcdefgh"));
    }
    @Test
    void requiresHttpsAndAnApprovedProviderHost() {
        LlmCredentialService service = new LlmCredentialService(mock(LlmCredentialMapper.class),
                new SecretCryptoService("test-encryption-key"), "api.openai.com");
        assertThrows(IllegalArgumentException.class,
                () -> service.unsavedConfig("OPENAI_COMPATIBLE", "http://api.openai.com", "model", "abcdefgh"));
        assertThrows(IllegalArgumentException.class,
                () -> service.unsavedConfig("OPENAI_COMPATIBLE", "https://other.example", "model", "abcdefgh"));
        assertEquals("https://api.openai.com/v1",
                service.unsavedConfig("OPENAI_COMPATIBLE", null, "model", "abcdefgh").baseUrl());
    }
}
