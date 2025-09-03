package com.example.imservice.entity;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import javax.persistence.*;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.time.LocalDateTime;

@Entity
@Table(name = "messages")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Message {
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @NotBlank
    @Size(max = 4000)
    @Column(nullable = false, length = 4000)
    private String content;
    
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MessageType type = MessageType.TEXT;
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sender_id", nullable = false)
    @NotNull
    private User sender;
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "receiver_id")
    private User receiver;
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conversation_id", nullable = false)
    @NotNull
    private Conversation conversation;
    
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MessageStatus status = MessageStatus.SENT;
    
    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;
    
    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;
    
    @Column(name = "read_at")
    private LocalDateTime readAt;
    
    @Column(name = "edited_at")
    private LocalDateTime editedAt;
    
    @Column(name = "is_edited")
    private Boolean isEdited = false;
    
    @Column(name = "reply_to_message_id")
    private Long replyToMessageId;
    
    @PrePersist
    protected void onCreate() {
        sentAt = LocalDateTime.now();
    }
    
    public enum MessageType {
        TEXT, IMAGE, FILE, AUDIO, VIDEO, SYSTEM
    }
    
    public enum MessageStatus {
        SENT, DELIVERED, READ, FAILED
    }
    
    public boolean isDelivered() {
        return deliveredAt != null;
    }
    
    public boolean isRead() {
        return readAt != null;
    }
    
    public void markAsDelivered() {
        if (deliveredAt == null) {
            deliveredAt = LocalDateTime.now();
            status = MessageStatus.DELIVERED;
        }
    }
    
    public void markAsRead() {
        if (readAt == null) {
            readAt = LocalDateTime.now();
            status = MessageStatus.READ;
            if (deliveredAt == null) {
                deliveredAt = LocalDateTime.now();
            }
        }
    }
}