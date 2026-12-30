package com.voiceassistant.model;

import com.voiceassistant.security.EncryptedNumberConverter;
import com.voiceassistant.security.EncryptedTextConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/** What the user answered at the start and at the end of a day. Every answer is encrypted and optional. */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"owner_id", "day"}))
@Getter
@NoArgsConstructor
public class DayReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private AppUser owner;

    @Column(nullable = false)
    private LocalDate day;

    /** What the user is grateful for. */
    @Setter
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    private String gratitude;

    /** What matters to the user during the day. */
    @Setter
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    private String intention;

    /** How the day went, from 1 to 5. */
    @Setter
    @Convert(converter = EncryptedNumberConverter.class)
    @Column(columnDefinition = "TEXT")
    private Integer score;

    /** How the user feels, from 1 to 5. */
    @Setter
    @Convert(converter = EncryptedNumberConverter.class)
    @Column(columnDefinition = "TEXT")
    private Integer mood;

    /** What the user wants to remember. */
    @Setter
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    private String memory;

    public DayReview(AppUser owner, LocalDate day) {
        this.owner = owner;
        this.day = day;
    }
}
