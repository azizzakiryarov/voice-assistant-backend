package com.voiceassistant.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.voiceassistant.security.EncryptedTextConverter;
import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@Data
public class Meeting {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    private String title;
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    private String description;
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    private String location;
    private LocalDateTime startTimestamp;
    private LocalDateTime endTimestamp;
    @OneToMany(cascade = CascadeType.ALL)
    private List<Participants> participants;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private ItemArea area;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    private AppUser owner;

    /** Items saved before the choice existed are private. */
    public ItemArea getArea() {
        return area == null ? ItemArea.PRIVATE : area;
    }
}
