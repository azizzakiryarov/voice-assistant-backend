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
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/** What the user wrote before and after a week. Every answer is encrypted and optional. */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"owner_id", "monday"}))
@Getter
@NoArgsConstructor
public class WeekReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private AppUser owner;

    /** Tells which week it is, also for someone whose weeks begin on another day. */
    @Column(nullable = false)
    private LocalDate monday;

    /** What the user wants from the week. */
    @Setter
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    private String intention;

    /** What went well. */
    @Setter
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    private String wins;

    /** What the user learned. */
    @Setter
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    private String lessons;

    public WeekReview(AppUser owner, LocalDate monday) {
        this.owner = owner;
        this.monday = monday;
    }
}
