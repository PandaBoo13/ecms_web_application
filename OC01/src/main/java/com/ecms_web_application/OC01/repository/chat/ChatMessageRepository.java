package com.ecms_web_application.OC01.repository.chat;

import com.ecms_web_application.OC01.entity.chat.ChatMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    /** Load tin nhắn mới nhất theo trang (pageable.sort = id DESC) */
    Page<ChatMessage> findByConversationId(Long conversationId, Pageable pageable);

    /** Cursor pagination: lấy các tin cũ hơn messageId cho trước */
    Page<ChatMessage> findByConversationIdAndIdLessThanOrderByIdDesc(
            Long conversationId, Long beforeId, Pageable pageable);

    Optional<ChatMessage> findByIdAndIsDeletedFalse(Long id);

    List<ChatMessage> findByIdIn(Collection<Long> ids);

    @Query("""
        SELECT m FROM ChatMessage m
        WHERE m.conversation.id = :conversationId
          AND m.isDeleted = false
          AND LOWER(COALESCE(m.content, '')) LIKE LOWER(CONCAT('%', :keyword, '%'))
        ORDER BY m.id DESC
        """)
    Page<ChatMessage> searchInConversation(
            @Param("conversationId") Long conversationId,
            @Param("keyword") String keyword,
            Pageable pageable
    );

    @Modifying
    @Query("""
        UPDATE ChatMessage m
        SET m.isDeleted = true,
            m.deletedAt = :now
        WHERE m.id = :id
        """)
    int softDelete(@Param("id") Long id, @Param("now") LocalDateTime now);

    long countByConversationIdAndIsDeletedFalse(Long conversationId);
}