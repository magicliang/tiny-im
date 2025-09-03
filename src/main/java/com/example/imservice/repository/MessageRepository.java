package com.example.imservice.repository;

import com.example.imservice.entity.Message;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface MessageRepository extends JpaRepository<Message, Long> {
    
    Page<Message> findByConversationIdOrderBySentAtDesc(Long conversationId, Pageable pageable);
    
    @Query("SELECT m FROM Message m WHERE m.conversation.id = :conversationId AND m.sentAt > :since ORDER BY m.sentAt ASC")
    List<Message> findRecentMessages(@Param("conversationId") Long conversationId, @Param("since") LocalDateTime since);
    
    @Query("SELECT m FROM Message m WHERE m.receiver.id = :userId AND m.status != 'READ'")
    List<Message> findUnreadMessages(@Param("userId") Long userId);
    
    @Query("SELECT COUNT(m) FROM Message m WHERE m.receiver.id = :userId AND m.status != 'read'")
    long countUnreadMessages(@Param("userId") Long userId);
    
    @Query("SELECT m FROM Message m WHERE m.conversation.id = :conversationId AND m.content LIKE %:query%")
    List<Message> searchMessagesInConversation(@Param("conversationId") Long conversationId, @Param("query") String query);
    
    @Query("SELECT COUNT(m) FROM Message m WHERE m.conversation.id = :conversationId")
    long countMessagesByConversation(@Param("conversationId") Long conversationId);
    
    @Query("SELECT m FROM Message m WHERE m.sender.id = :userId AND m.sentAt BETWEEN :start AND :end")
    List<Message> findMessagesBySenderAndDateRange(@Param("userId") Long userId, 
                                                  @Param("start") LocalDateTime start, 
                                                  @Param("end") LocalDateTime end);
}