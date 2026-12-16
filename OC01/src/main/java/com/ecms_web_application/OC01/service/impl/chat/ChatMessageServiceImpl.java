package com.ecms_web_application.OC01.service.impl.chat;

import com.ecms_web_application.OC01.dto.request.chat.SendMessageRequest;
import com.ecms_web_application.OC01.dto.request.chat.UpdateMessageRequest;
import com.ecms_web_application.OC01.dto.response.chat.ChatMessageAttachmentResponse;
import com.ecms_web_application.OC01.dto.response.chat.ChatMessagePageResponse;
import com.ecms_web_application.OC01.dto.response.chat.ChatMessageResponse;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.chat.ChatConversation;
import com.ecms_web_application.OC01.entity.chat.ChatMessage;
import com.ecms_web_application.OC01.entity.chat.ChatMessageAttachment;
import com.ecms_web_application.OC01.entity.chat.ChatParticipant;
import com.ecms_web_application.OC01.entity.enums.ChatStatus;
import com.ecms_web_application.OC01.entity.enums.ConversationType;
import com.ecms_web_application.OC01.entity.enums.MessageType;
import com.ecms_web_application.OC01.exception.ErrorHandler;
import com.ecms_web_application.OC01.generic.mapper.ChatMapper;
import com.ecms_web_application.OC01.repository.AccountRepository;
import com.ecms_web_application.OC01.repository.chat.ChatConversationRepository;
import com.ecms_web_application.OC01.repository.chat.ChatMessageAttachmentRepository;
import com.ecms_web_application.OC01.repository.chat.ChatMessageRepository;
import com.ecms_web_application.OC01.repository.chat.ChatParticipantRepository;
import com.ecms_web_application.OC01.service.chat.ChatMessageService;
import com.ecms_web_application.OC01.service.chat.ChatPermissions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatMessageServiceImpl implements ChatMessageService {

    private final ChatMessageRepository messageRepo;
    private final ChatMessageAttachmentRepository attachmentRepo;
    private final ChatConversationRepository conversationRepo;
    private final ChatParticipantRepository participantRepo;
    private final AccountRepository accountRepo;
    private final ChatMapper mapper;

    // =====================================================================
    // SEND MESSAGE
    // =====================================================================
    @Override
    @Transactional
    public ChatMessageResponse sendMessage(
            Long conversationId, Long senderAccountId, SendMessageRequest req) {

        ChatConversation conv = conversationRepo.findById(conversationId)
                .orElseThrow(() -> new ErrorHandler(HttpStatus.NOT_FOUND, "Hội thoại không tồn tại"));

        ChatParticipant senderPart = participantRepo
                .findByConversationIdAndAccountId(conversationId, senderAccountId)
                .orElseThrow(() -> new ErrorHandler(HttpStatus.FORBIDDEN, "Bạn không thuộc hội thoại này"));

        if (!ChatPermissions.canSendMessage(conv, senderPart)) {
            throw new ErrorHandler(HttpStatus.FORBIDDEN, "Bạn không thể gửi tin nhắn trong hội thoại này");
        }

        MessageType type = req.getMessageType() != null ? req.getMessageType() : MessageType.TEXT;

        // Validate
        if (type == MessageType.TEXT && (req.getContent() == null || req.getContent().isBlank())) {
            throw new ErrorHandler(HttpStatus.BAD_REQUEST, "Nội dung tin nhắn không được để trống");
        }
        boolean hasAttach = req.getAttachments() != null && !req.getAttachments().isEmpty();
        if (type != MessageType.TEXT && !hasAttach
                && (req.getFileUrl() == null || req.getFileUrl().isBlank())) {
            throw new ErrorHandler(HttpStatus.BAD_REQUEST, "Tin nhắn đính kèm cần có file_url hoặc attachments");
        }
        if (req.getReplyToMessageId() != null) {
            ChatMessage replied = messageRepo.findByIdAndIsDeletedFalse(req.getReplyToMessageId())
                    .orElseThrow(() -> new ErrorHandler(HttpStatus.BAD_REQUEST, "Tin nhắn được reply không tồn tại"));
            if (!Objects.equals(replied.getConversation().getId(), conversationId)) {
                throw new ErrorHandler(HttpStatus.BAD_REQUEST, "Tin nhắn được reply không thuộc hội thoại này");
            }
        }

        Account sender = accountRepo.findById(senderAccountId)
                .orElseThrow(() -> new ErrorHandler(HttpStatus.NOT_FOUND, "Account không tồn tại"));

        ChatMessage msg = new ChatMessage();
        msg.setConversation(conv);
        msg.setSender(sender);
        msg.setMessageType(type);
        msg.setContent(req.getContent());
        msg.setFileUrl(req.getFileUrl());
        msg.setFileName(req.getFileName());
        msg.setFileSize(req.getFileSize());
        msg.setMimeType(req.getMimeType());
        msg.setFileFormat(req.getFileFormat());
        msg.setReplyToMessageId(req.getReplyToMessageId());
        msg.setIsDeleted(false);
        msg.setIsEdited(false);
        msg.setCreatedAt(LocalDateTime.now());
        msg.setUpdatedAt(LocalDateTime.now());
        msg = messageRepo.save(msg);

        List<ChatMessageAttachment> savedAttachments = new ArrayList<>();

        // Nếu top-level file_url không truyền mà có attachments -> lấy cái đầu làm file_url đại diện
        if (msg.getFileUrl() == null && hasAttach) {
            SendMessageRequest.AttachmentInput first = req.getAttachments().get(0);
            msg.setFileUrl(first.getFileUrl());
            msg.setFileName(first.getFileName());
            msg.setFileSize(first.getFileSize());
            msg.setMimeType(first.getMimeType());
            msg.setFileFormat(first.getFileFormat());
            msg = messageRepo.save(msg);
        }

        if (hasAttach) {
            for (SendMessageRequest.AttachmentInput in : req.getAttachments()) {
                if (in.getFileUrl() == null || in.getFileUrl().isBlank()) continue;
                ChatMessageAttachment att = new ChatMessageAttachment();
                att.setMessage(msg);
                att.setFileUrl(in.getFileUrl());
                att.setFileName(in.getFileName());
                att.setFileSize(in.getFileSize());
                att.setMimeType(in.getMimeType());
                att.setFileFormat(in.getFileFormat());
                att.setWidth(in.getWidth());
                att.setHeight(in.getHeight());
                att.setDuration(in.getDuration());
                att.setCreatedAt(LocalDateTime.now());
                savedAttachments.add(attachmentRepo.save(att));
            }
        }

        // Cập nhật con trỏ tin nhắn cuối trên conversation
        LocalDateTime sentAt = msg.getCreatedAt();
        conversationRepo.updateLastMessage(conversationId, msg.getId(), sentAt);

        // Preview
        String preview = mapper.buildPreview(msg);

        // Tăng unread cho người khác (chỉ những ai ACTIVE)
        participantRepo.incrementUnreadForOthers(conversationId, senderAccountId, preview, ChatStatus.ACTIVE);

        // Sender: cập nhật preview + đánh dấu đã đọc tới message này (unread = 0)
        participantRepo.updatePreviewForAccount(conversationId, senderAccountId, preview);
        participantRepo.markRead(conversationId, senderAccountId, msg.getId());

        // Reply preview
        String replyPreview = null;
        if (msg.getReplyToMessageId() != null) {
            replyPreview = messageRepo.findById(msg.getReplyToMessageId())
                    .map(mapper::buildReplyPreview).orElse(null);
        }

        return mapper.toMessageResponse(msg, savedAttachments, replyPreview);
    }

    // =====================================================================
    // LIST MESSAGES (cursor pagination)
    // =====================================================================
    @Override
    @Transactional(readOnly = true)
    public ChatMessagePageResponse listMessages(
            Long conversationId, Long currentAccountId, Long beforeId, int limit) {

        ChatParticipant me = participantRepo
                .findByConversationIdAndAccountId(conversationId, currentAccountId)
                .orElseThrow(() -> new ErrorHandler(HttpStatus.FORBIDDEN, "Bạn không thuộc hội thoại này"));

        if (!ChatPermissions.canRead(me)) {
            throw new ErrorHandler(HttpStatus.FORBIDDEN, "Bạn không còn quyền đọc hội thoại này");
        }

        int safeLimit = Math.max(1, Math.min(limit <= 0 ? 30 : limit, 100));
        Pageable pageable = PageRequest.of(0, safeLimit + 1, Sort.by(Sort.Direction.DESC, "id"));

        Page<ChatMessage> page = (beforeId == null)
                ? messageRepo.findByConversationId(conversationId, pageable)
                : messageRepo.findByConversationIdAndIdLessThanOrderByIdDesc(
                conversationId, beforeId, pageable);

        List<ChatMessage> fetched = new ArrayList<>(page.getContent());
        boolean hasMore = fetched.size() > safeLimit;
        if (hasMore) fetched = fetched.subList(0, safeLimit);

        // Đảo lại thành chronological (cũ -> mới)
        Collections.reverse(fetched);

        List<ChatMessageResponse> items = mapMessages(fetched);
        Long nextCursorId = fetched.isEmpty() ? null : fetched.get(0).getId();

        return ChatMessagePageResponse.builder()
                .items(items)
                .hasMore(hasMore)
                .nextCursorId(nextCursorId)
                .build();
    }

    // =====================================================================
    // SEARCH
    // =====================================================================
    @Override
    @Transactional(readOnly = true)
    public Page<ChatMessageResponse> searchMessages(
            Long conversationId, Long currentAccountId, String keyword, Pageable pageable) {

        ChatParticipant me = participantRepo
                .findByConversationIdAndAccountId(conversationId, currentAccountId)
                .orElseThrow(() -> new ErrorHandler(HttpStatus.FORBIDDEN, "Bạn không thuộc hội thoại này"));
        if (!ChatPermissions.canRead(me)) {
            throw new ErrorHandler(HttpStatus.FORBIDDEN, "Bạn không còn quyền đọc hội thoại này");
        }

        String kw = keyword == null ? "" : keyword.trim();
        Page<ChatMessage> page = messageRepo.searchInConversation(conversationId, kw, pageable);

        // Batch map
        List<ChatMessage> content = page.getContent();
        List<ChatMessageResponse> mapped = mapMessages(content);
        return new org.springframework.data.domain.PageImpl<>(mapped, pageable, page.getTotalElements());
    }

    // =====================================================================
    // EDIT
    // =====================================================================
    @Override
    @Transactional
    public ChatMessageResponse editMessage(
            Long messageId, Long currentAccountId, UpdateMessageRequest req) {

        ChatMessage msg = messageRepo.findById(messageId)
                .orElseThrow(() -> new ErrorHandler(HttpStatus.NOT_FOUND, "Tin nhắn không tồn tại"));

        if (Boolean.TRUE.equals(msg.getIsDeleted())) {
            throw new ErrorHandler(HttpStatus.BAD_REQUEST, "Tin nhắn đã bị xóa, không thể sửa");
        }
        if (msg.getMessageType() != MessageType.TEXT) {
            throw new ErrorHandler(HttpStatus.BAD_REQUEST, "Chỉ có thể sửa tin nhắn văn bản");
        }
        if (!Objects.equals(msg.getSender().getId(), currentAccountId)) {
            throw new ErrorHandler(HttpStatus.FORBIDDEN, "Chỉ người gửi mới được sửa tin nhắn");
        }
        if (req.getContent() == null || req.getContent().isBlank()) {
            throw new ErrorHandler(HttpStatus.BAD_REQUEST, "Nội dung không được để trống");
        }

        msg.setContent(req.getContent());
        msg.setIsEdited(true);
        msg.setEditedAt(LocalDateTime.now());
        msg = messageRepo.save(msg);

        // Nếu đây là tin cuối cùng của conversation -> cập nhật preview
        ChatConversation conv = msg.getConversation();
        if (Objects.equals(conv.getLastMessageId(), msg.getId())) {
            String preview = mapper.buildPreview(msg);
            participantRepo.findByConversationId(conv.getId())
                    .forEach(p -> {
                        p.setLastMessagePreview(preview);
                        participantRepo.save(p);
                    });
        }

        List<ChatMessageAttachment> atts = attachmentRepo.findByMessageId(msg.getId());
        String replyPreview = msg.getReplyToMessageId() == null ? null
                : messageRepo.findById(msg.getReplyToMessageId())
                .map(mapper::buildReplyPreview).orElse(null);
        return mapper.toMessageResponse(msg, atts, replyPreview);
    }

    // =====================================================================
    // DELETE (soft)
    // =====================================================================
    @Override
    @Transactional
    public void deleteMessage(Long messageId, Long currentAccountId) {
        ChatMessage msg = messageRepo.findById(messageId)
                .orElseThrow(() -> new ErrorHandler(HttpStatus.NOT_FOUND, "Tin nhắn không tồn tại"));

        if (Boolean.TRUE.equals(msg.getIsDeleted())) return;

        boolean isSender = Objects.equals(msg.getSender().getId(), currentAccountId);
        boolean canModerate = false;

        if (!isSender) {
            // Cho phép OWNER/ADMIN của GROUP xóa tin của MEMBER
            ChatConversation conv = msg.getConversation();
            if (conv.getConversationType() == ConversationType.GROUP) {
                ChatParticipant actor = participantRepo
                        .findByConversationIdAndAccountId(conv.getId(), currentAccountId)
                        .orElse(null);
                ChatParticipant target = participantRepo
                        .findByConversationIdAndAccountId(conv.getId(), msg.getSender().getId())
                        .orElse(null);
                if (actor != null && target != null
                        && ChatPermissions.canManageMember(actor, target)) {
                    canModerate = true;
                }
            }
        }

        if (!isSender && !canModerate) {
            throw new ErrorHandler(HttpStatus.FORBIDDEN, "Bạn không có quyền xóa tin nhắn này");
        }

        messageRepo.softDelete(messageId, LocalDateTime.now());
    }

    // =====================================================================
    // BATCH MAPPING (tránh N+1)
    // =====================================================================
    private List<ChatMessageResponse> mapMessages(List<ChatMessage> messages) {
        if (messages.isEmpty()) return Collections.emptyList();

        List<Long> msgIds = messages.stream().map(ChatMessage::getId).toList();

        // Batch attachments
        Map<Long, List<ChatMessageAttachment>> attMap = attachmentRepo.findByMessageIdIn(msgIds)
                .stream()
                .collect(Collectors.groupingBy(a -> a.getMessage().getId()));

        // Batch reply messages
        Set<Long> replyIds = messages.stream()
                .map(ChatMessage::getReplyToMessageId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> replyPreviewMap = replyIds.isEmpty()
                ? Collections.emptyMap()
                : messageRepo.findByIdIn(replyIds).stream()
                .collect(Collectors.toMap(
                        ChatMessage::getId,
                        mapper::buildReplyPreview,
                        (a, b) -> a));

        return messages.stream().map(m -> {
            List<ChatMessageAttachment> atts = attMap.getOrDefault(m.getId(), Collections.emptyList());
            String replyPreview = m.getReplyToMessageId() == null
                    ? null
                    : replyPreviewMap.get(m.getReplyToMessageId());
            return mapper.toMessageResponse(m, atts, replyPreview);
        }).toList();
    }
}