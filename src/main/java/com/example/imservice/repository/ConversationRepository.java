package com.example.imservice.repository;

import com.example.imservice.entity.Conversation;
import com.example.imservice.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, Long> {
    
    @Query("SELECT c FROM Conversation c JOIN c.participants p WHERE p.id = :userId ORDER BY c.lastMessageAt DESC")
    List<Conversation> findByParticipantId(@Param("userId") Long userId);
    
    @Query("SELECT c FROM Conversation c WHERE c.type = 'DIRECT' AND " +
           "EXISTS (SELECT 1 FROM c.participants p1 WHERE p1.id = :user1Id) AND " +
           "EXISTS (SELECT 1 FROM c.participants p2 WHERE p2.id = :user2Id)")
    Optional<Conversation> findDirectConversation(@Param("user1Id") Long user1Id, @Param("user2Id") Long user2Id);
    
    @Query("SELECT c FROM Conversation c WHERE c.type = 'GROUP' AND c.name LIKE %:name%")
    List<Conversation> findGroupConversationsByName(@Param("name") String name);
    
    @Query("SELECT COUNT(c) FROM Conversation c JOIN c.participants p WHERE p.id = :userId AND c.type = 'GROUP'")
    long countGroupConversationsByUserId(@Param("userId") Long userId);
    
    @Query("SELECT c FROM Conversation c WHERE SIZE(c.participants) > :minSize ORDER BY SIZE(c.participants) DESC")
    List<Conversation> findLargeConversations(@Param("minSize") int minSize);
}