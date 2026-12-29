package com.voiceassistant.security;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Put {@code @Convert(converter = EncryptedTextConverter.class)} on every column that holds the user's own text. */
@Component
@Converter
@RequiredArgsConstructor
public class EncryptedTextConverter implements AttributeConverter<String, String> {

    private final TextCipher textCipher;

    @Override
    public String convertToDatabaseColumn(String plainText) {
        return textCipher.encrypt(plainText);
    }

    @Override
    public String convertToEntityAttribute(String storedText) {
        return textCipher.decrypt(storedText);
    }
}
