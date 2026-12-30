package com.voiceassistant.model;

import com.voiceassistant.security.EncryptedTextConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Something the user wants to do every day. */
@Entity
@Getter
@NoArgsConstructor
public class Habit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private AppUser owner;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT", nullable = false)
    private String name;

    public Habit(AppUser owner, String name) {
        this.owner = owner;
        this.name = name;
    }
}
