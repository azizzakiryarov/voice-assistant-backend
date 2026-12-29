package com.voiceassistant.model;

import com.voiceassistant.security.EncryptedTextConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The key to a user's Google account. Kept apart from {@link AppUser} so that it never follows a profile out. */
@Entity
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class GoogleRefreshToken {
    @Id
    private String googleSubject;

    @Setter
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT", nullable = false)
    private String token;
}
