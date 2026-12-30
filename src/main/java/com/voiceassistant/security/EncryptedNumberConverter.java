package com.voiceassistant.security;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** For numbers that say something about the user, such as a mood. The column is text. */
@Component
@Converter
@RequiredArgsConstructor
public class EncryptedNumberConverter implements AttributeConverter<Integer, String> {

    private final TextCipher textCipher;

    @Override
    public String convertToDatabaseColumn(Integer number) {
        return number == null ? null : textCipher.encrypt(number.toString());
    }

    @Override
    public Integer convertToEntityAttribute(String storedText) {
        return storedText == null ? null : Integer.valueOf(textCipher.decrypt(storedText));
    }
}
