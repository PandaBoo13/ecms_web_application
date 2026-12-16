// src/hooks/useChat.ts
import { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { useAuth } from './useAuth';
import { connectWs, subscribeWs } from '../services/wsClient';
import * as chatService from '../services/api/chat';
import type {
  ChatConversationDetailResponse,
  ChatConversationResponse,
  ChatMessageResponse,
  ChatParticipantResponse,
  MessagePermission,
  ParticipantRole,
  SendMessageRequest,
  WsConversationEvent,
  WsUnreadChangedEvent,
} from '../services/types/chat';

/** Số tin nhắn mỗi lần tải (khớp default của BE) */
const MESSAGE_PAGE_SIZE = 50;
/** Số hội thoại tải về mỗi nhóm (active / archived) */
const CONVERSATION_PAGE_SIZE = 100;

export type ActiveConversation =
  | ChatConversationDetailResponse
  | ChatConversationResponse;

type AnyErr = { response?: { data?: { message?: string } }; message?: string };

const buildMessagePreview = (req: SendMessageRequest): string => {
  const text = req.content?.trim();
  if (text) return text.slice(0, 255);
  const count = req.attachments?.length ?? 0;
  if (count > 1) return `[Đính kèm ${count} tệp]`;
  if (req.fileName) return `[Tệp: ${req.fileName}]`.slice(0, 255);
  return `[${req.messageType || 'FILE'}]`;
};

export const useChat = (onError?: (msg: string) => void) => {
  const { user } = useAuth();
  const currentUserId = user?.accountId;

  // ═══════════════════════════════════════════════════════════
  // ERROR — giữ callback trong ref để mọi handler giữ identity ổn định
  // ═══════════════════════════════════════════════════════════
  const onErrorRef = useRef(onError);
  useEffect(() => {
    onErrorRef.current = onError;
  }, [onError]);

  const notify = useCallback((msg: string) => {
    onErrorRef.current?.(msg);
  }, []);

  const errMsg = useCallback(
    (err: unknown, fallback: string) => {
      const e = err as AnyErr | undefined;
      notify(e?.response?.data?.message || e?.message || fallback);
    },
    [notify],
  );

  // ═══════════════════════════════════════════════════════════
  // STATE
  // ═══════════════════════════════════════════════════════════
  const [conversations, setConversations] = useState<ChatConversationResponse[]>([]);
  const [activeConversation, setActiveConversation] =
    useState<ActiveConversation | null>(null);
  const [messages, setMessages] = useState<ChatMessageResponse[]>([]);
  const [participants, setParticipants] = useState<ChatParticipantResponse[]>([]);
  const [typingUsers, setTypingUsers] = useState<Set<number>>(new Set());
  /** accountId → lastReadMessageId */
  const [readReceipts, setReadReceipts] = useState<Record<number, number | null>>({});
  const [loading, setLoading] = useState(false);
  const [loadingMessages, setLoadingMessages] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [hasMoreMessages, setHasMoreMessages] = useState(false);

  /** Cursor (id tin nhắn cũ nhất hiện có) dùng để tải trang cũ hơn */
  const nextCursorIdRef = useRef<number | null>(null);

  const totalUnread = useMemo(
    () => conversations.reduce((s, c) => s + (c.unreadCount || 0), 0),
    [conversations],
  );

  const currentParticipant = useMemo(
    () =>
      participants.find((p) => p.account?.accountId === currentUserId) ?? null,
    [participants, currentUserId],
  );

  // ═══════════════════════════════════════════════════════════
  // FETCH
  // ═══════════════════════════════════════════════════════════
  const fetchConversations = useCallback(async () => {
    setLoading(true);
    try {
      const [activePage, archivedPage] = await Promise.all([
        chatService.getMyConversations({
          archived: false,
          page: 0,
          size: CONVERSATION_PAGE_SIZE,
        }),
        chatService.getMyConversations({
          archived: true,
          page: 0,
          size: CONVERSATION_PAGE_SIZE,
        }),
      ]);

      const merged = new Map<number, ChatConversationResponse>();
      for (const item of activePage?.content ?? []) {
        merged.set(item.id, { ...item, isArchived: Boolean(item.isArchived) });
      }
      for (const item of archivedPage?.content ?? []) {
        merged.set(item.id, { ...item, isArchived: true });
      }
      setConversations(Array.from(merged.values()));
    } catch (err) {
      errMsg(err, 'Không tải được danh sách hội thoại');
    } finally {
      setLoading(false);
    }
  }, [errMsg]);

  const fetchConversationDetail = useCallback(async (convId: number) => {
    try {
      const detail = await chatService.getConversationDetail(convId);
      if (!detail) return;
      setActiveConversation(detail);
      if (Array.isArray(detail.participants)) {
        setParticipants(detail.participants);
      }
    } catch (err) {
      console.error('[useChat] fetchConversationDetail:', err);
    }
  }, []);

  const fetchMessages = useCallback(
    async (convId: number) => {
      setLoadingMessages(true);
      try {
        const page = await chatService.getMessages(
          convId,
          undefined,
          MESSAGE_PAGE_SIZE,
        );
        const items = Array.isArray(page?.items) ? page.items : [];
        setMessages(items);
        nextCursorIdRef.current = page?.nextCursorId ?? null;
        setHasMoreMessages(Boolean(page?.hasMore));

        if (items.length > 0) {
          const lastId = items[items.length - 1].id;
          chatService.markRead(convId, lastId).catch(() => {});
          setConversations((prev) =>
            prev.map((c) => (c.id === convId ? { ...c, unreadCount: 0 } : c)),
          );
        }
      } catch (err) {
        errMsg(err, 'Không tải được tin nhắn');
      } finally {
        setLoadingMessages(false);
      }
    },
    [errMsg],
  );

  /** Tải lô tin nhắn cũ hơn theo cursor */
  const loadOlderMessages = useCallback(async () => {
    if (!activeConversation || loadingMore || !hasMoreMessages) return;
    const cursor = nextCursorIdRef.current;
    if (cursor == null) {
      setHasMoreMessages(false);
      return;
    }

    setLoadingMore(true);
    try {
      const page = await chatService.getMessages(
        activeConversation.id,
        cursor,
        MESSAGE_PAGE_SIZE,
      );
      const items = Array.isArray(page?.items) ? page.items : [];

      if (items.length === 0) {
        setHasMoreMessages(false);
        return;
      }

      setMessages((prev) => {
        const ids = new Set(prev.map((m) => m.id));
        const merged = items.filter((m) => !ids.has(m.id));
        return [...merged, ...prev];
      });
      nextCursorIdRef.current = page?.nextCursorId ?? null;
      setHasMoreMessages(Boolean(page?.hasMore));
    } catch (err) {
      errMsg(err, 'Không tải thêm được tin nhắn');
    } finally {
      setLoadingMore(false);
    }
  }, [activeConversation, loadingMore, hasMoreMessages, errMsg]);

  // ═══════════════════════════════════════════════════════════
  // NAV
  // ═══════════════════════════════════════════════════════════
  const selectConversation = useCallback(
    async (conv: ActiveConversation) => {
      setActiveConversation(conv);
      setMessages([]);
      setParticipants(
        'participants' in conv && Array.isArray(conv.participants)
          ? conv.participants
          : [],
      );
      setReadReceipts({});
      setTypingUsers(new Set());
      setHasMoreMessages(false);
      nextCursorIdRef.current = null;
      await Promise.all([
        fetchMessages(conv.id),
        fetchConversationDetail(conv.id),
      ]);
    },
    [fetchMessages, fetchConversationDetail],
  );

  const closeConversation = useCallback(() => {
    setActiveConversation(null);
    setMessages([]);
    setParticipants([]);
    setReadReceipts({});
    setTypingUsers(new Set());
    setHasMoreMessages(false);
    nextCursorIdRef.current = null;
  }, []);

  // ═══════════════════════════════════════════════════════════
  // SEND (nhận SendMessageRequest hoặc string)
  // ═══════════════════════════════════════════════════════════
  const sendMessage = useCallback(
    async (
      payloadOrContent: SendMessageRequest | string,
      replyToMessageId?: number | null,
    ) => {
      const cid = activeConversation?.id;
      if (!cid) return;

      const request: SendMessageRequest =
        typeof payloadOrContent === 'string'
          ? {
              messageType: 'TEXT',
              content: payloadOrContent.trim(),
              replyToMessageId: replyToMessageId ?? undefined,
            }
          : {
              ...payloadOrContent,
              content: payloadOrContent.content?.trim() || undefined,
              replyToMessageId:
                payloadOrContent.replyToMessageId ?? replyToMessageId ?? undefined,
            };

      const hasContent = Boolean(request.content);
      const hasAttachment =
        Boolean(request.fileUrl) || (request.attachments?.length ?? 0) > 0;
      if (!hasContent && !hasAttachment) return;

      try {
        const created: ChatMessageResponse = await chatService.sendMessage(
          cid,
          request,
        );

        // WS echo có thể về trước khi HTTP resolve → dedupe theo id
        if (created?.id) {
          setMessages((prev) =>
            prev.some((m) => m.id === created.id) ? prev : [...prev, created],
          );
        }

        setConversations((prev) =>
          prev.map((c) =>
            c.id === cid
              ? {
                  ...c,
                  lastMessageId: created?.id ?? c.lastMessageId,
                  lastMessageAt: created?.createdAt ?? new Date().toISOString(),
                  lastMessagePreview: buildMessagePreview(request),
                  unreadCount: 0,
                }
              : c,
          ),
        );

        return created;
      } catch (err) {
        errMsg(err, 'Gửi tin nhắn thất bại');
        throw err;
      }
    },
    [activeConversation?.id, errMsg],
  );

  const sendTyping = useCallback(() => {}, []);

  // ═══════════════════════════════════════════════════════════
  // WS — kết nối 1 lần (wsClient tự dedupe)
  // ═══════════════════════════════════════════════════════════
  useEffect(() => {
    if (!currentUserId) return;
    connectWs();
  }, [currentUserId]);

  // ═══════════════════════════════════════════════════════════
  // WS GLOBAL — /user/queue/errors & /topic/user/{accountId}
  // ═══════════════════════════════════════════════════════════
  useEffect(() => {
    if (!currentUserId) return;

    const unsubError = subscribeWs(
      '/user/queue/errors',
      (payload: { message?: string }) => {
        notify(payload?.message || 'Đã có lỗi xảy ra');
      },
    );

    const unsubUser = subscribeWs(
      `/topic/user/${currentUserId}`,
      (evt: WsUnreadChangedEvent) => {
        if (evt?.type !== 'UNREAD_CHANGED' || !evt.data) return;
        const { conversationId, unreadCount, preview } = evt.data;

        setConversations((prev) => {
          const exists = prev.some((c) => c.id === conversationId);
          if (!exists) {
            void fetchConversations();
            return prev;
          }
          const isOpen = activeConversation?.id === conversationId;
          return prev.map((c) =>
            c.id === conversationId
              ? {
                  ...c,
                  unreadCount: isOpen ? 0 : unreadCount,
                  lastMessagePreview:
                    preview !== undefined ? preview : c.lastMessagePreview,
                  lastMessageAt: new Date().toISOString(),
                }
              : c,
          );
        });
      },
    );

    return () => {
      unsubError();
      unsubUser();
    };
  }, [currentUserId, notify, fetchConversations, activeConversation?.id]);

  // ═══════════════════════════════════════════════════════════
  // WS CONVERSATION-SCOPED — /topic/conversation/{id}
  // ═══════════════════════════════════════════════════════════
  useEffect(() => {
    const cid = activeConversation?.id;
    if (!cid) return;

    const upsertParticipant = (incoming: ChatParticipantResponse) => {
      const targetAccId = incoming.account?.accountId;
      if (targetAccId == null) {
        void fetchConversationDetail(cid);
        return;
      }
      setParticipants((prev) => {
        const idx = prev.findIndex((p) => p.account?.accountId === targetAccId);
        if (idx === -1) return [...prev, incoming];
        const next = [...prev];
        next[idx] = { ...next[idx], ...incoming };
        return next;
      });
    };

    const unsubConv = subscribeWs(
      `/topic/conversation/${cid}`,
      (evt: WsConversationEvent) => {
        if (!evt?.type) return;

        switch (evt.type) {
          case 'MESSAGE_CREATED': {
            const m = evt.data;
            if (!m?.id) return;
            setMessages((prev) =>
              prev.some((x) => x.id === m.id) ? prev : [...prev, m],
            );
            if (m.sender?.accountId !== currentUserId) {
              chatService.markRead(cid, m.id).catch(() => {});
            }
            setConversations((prev) =>
              prev.map((c) =>
                c.id === cid
                  ? {
                      ...c,
                      lastMessageId: m.id,
                      lastMessageAt: m.createdAt,
                      lastMessagePreview:
                        m.messageType === 'TEXT'
                          ? (m.content || '').slice(0, 255)
                          : m.content?.trim() || `[${m.messageType}]`,
                      unreadCount: 0,
                    }
                  : c,
              ),
            );
            break;
          }

          case 'MESSAGE_UPDATED': {
            const updated = evt.data;
            if (!updated?.id) return;
            setMessages((prev) =>
              prev.map((m) => (m.id === updated.id ? updated : m)),
            );
            break;
          }

          case 'MESSAGE_DELETED': {
            const deletedId = evt.data?.id;
            if (!deletedId) return;
            setMessages((prev) =>
              prev.map((m) =>
                m.id === deletedId ? { ...m, isDeleted: true } : m,
              ),
            );
            break;
          }

          case 'PARTICIPANT_ADDED':
          case 'PARTICIPANT_UPDATED':
          case 'ROLE_CHANGED':
          case 'OWNER_TRANSFERRED': {
            if (evt.data) {
              upsertParticipant(evt.data);
            }
            break;
          }

          case 'PARTICIPANT_REMOVED': {
            const removedAccId = evt.data?.accountId;
            if (removedAccId === currentUserId) {
              setConversations((prev) => prev.filter((c) => c.id !== cid));
              closeConversation();
            } else if (removedAccId != null) {
              setParticipants((prev) =>
                prev.filter((p) => p.account?.accountId !== removedAccId),
              );
            }
            break;
          }

          case 'SETTINGS_UPDATED': {
            const detail = evt.data;
            if (!detail) return;
            setActiveConversation((prev) =>
              prev && prev.id === cid ? { ...prev, ...detail } : prev,
            );
            setConversations((prev) =>
              prev.map((c) =>
                c.id === cid
                  ? {
                      ...c,
                      name: detail.name ?? c.name,
                      messagePermission:
                        detail.messagePermission ?? c.messagePermission,
                    }
                  : c,
              ),
            );
            break;
          }
        }
      },
    );

    return () => {
      try {
        unsubConv();
      } catch {
        /* ignore */
      }
    };
  }, [
    activeConversation?.id,
    currentUserId,
    fetchConversationDetail,
    closeConversation,
  ]);

  // ═══════════════════════════════════════════════════════════
  // HANDLERS — thành viên / quyền
  // ═══════════════════════════════════════════════════════════
  const wrap = useCallback(
    async (fn: () => Promise<unknown>, errText?: string) => {
      const cid = activeConversation?.id;
      try {
        await fn();
        if (cid) await fetchConversationDetail(cid);
      } catch (err) {
        errMsg(err, errText || 'Thao tác thất bại');
        throw err;
      }
    },
    [activeConversation?.id, fetchConversationDetail, errMsg],
  );

  const handleGrantRole = useCallback(
    (accountId: number, role: ParticipantRole) =>
      wrap(
        () =>
          chatService.updateParticipantRole(
            activeConversation!.id,
            accountId,
            role,
          ),
        'Không thể cấp quyền',
      ),
    [activeConversation, wrap],
  );

  const handleRevokeRole = useCallback(
    (accountId: number) =>
      wrap(
        () =>
          chatService.updateParticipantRole(
            activeConversation!.id,
            accountId,
            'MEMBER',
          ),
        'Không thể thu hồi quyền',
      ),
    [activeConversation, wrap],
  );

  const handleMuteMember = useCallback(
    (accountId: number, mutedUntil: string | null, reason?: string) =>
      wrap(
        () =>
          chatService.muteParticipant(activeConversation!.id, accountId, {
            mutedUntil,
            reason,
          }),
        'Không thể mute thành viên',
      ),
    [activeConversation, wrap],
  );

  const handleUnmuteMember = useCallback(
    (accountId: number) =>
      wrap(
        () => chatService.unmuteParticipant(activeConversation!.id, accountId),
        'Không thể bỏ mute',
      ),
    [activeConversation, wrap],
  );

  const handleBanMember = useCallback(
    (accountId: number, reason?: string) =>
      wrap(
        () =>
          chatService.banParticipant(
            activeConversation!.id,
            accountId,
            reason ?? 'Vi phạm nội quy',
          ),
        'Không thể ban thành viên',
      ),
    [activeConversation, wrap],
  );

  const handleUnbanMember = useCallback(
    (accountId: number) =>
      wrap(
        () => chatService.unbanParticipant(activeConversation!.id, accountId),
        'Không thể bỏ ban',
      ),
    [activeConversation, wrap],
  );

  const handleTransferOwnership = useCallback(
    (accountId: number) =>
      wrap(
        () => chatService.transferOwner(activeConversation!.id, accountId),
        'Không thể chuyển quyền OWNER',
      ),
    [activeConversation, wrap],
  );

  const handleRemoveMember = useCallback(
    (accountId: number) =>
      wrap(
        () => chatService.removeParticipant(activeConversation!.id, accountId),
        'Không thể xoá thành viên',
      ),
    [activeConversation, wrap],
  );

  const handleAddParticipants = useCallback(
    async (accountIds: number[]) => {
      const cid = activeConversation?.id;
      if (!cid || accountIds.length === 0) return;
      try {
        const updated = await chatService.inviteParticipants(cid, accountIds);
        if (Array.isArray(updated) && updated.length > 0) {
          setParticipants(updated);
        } else {
          await fetchConversationDetail(cid);
        }
      } catch (err) {
        errMsg(err, 'Thêm thành viên thất bại');
        throw err;
      }
    },
    [activeConversation?.id, fetchConversationDetail, errMsg],
  );

  // ═══════════════════════════════════════════════════════════
  // HANDLERS — hội thoại
  // ═══════════════════════════════════════════════════════════
  const handleUpdateMessagePermission = useCallback(
    async (perm: MessagePermission) => {
      if (!activeConversation) return;
      try {
        await chatService.updateConversationSettings(activeConversation.id, {
          messagePermission: perm,
        });
        setActiveConversation((prev) =>
          prev ? { ...prev, messagePermission: perm } : prev,
        );
        setConversations((prev) =>
          prev.map((c) =>
            c.id === activeConversation.id
              ? { ...c, messagePermission: perm }
              : c,
          ),
        );
      } catch (err) {
        errMsg(err, 'Không thể đổi quyền gửi tin');
        throw err;
      }
    },
    [activeConversation, errMsg],
  );

  const handleUpdateName = useCallback(
    async (newName: string) => {
      if (!activeConversation) return;
      const name = newName.trim();
      if (!name) return;
      try {
        await chatService.updateConversationSettings(activeConversation.id, {
          name,
        });
        setActiveConversation((prev) => (prev ? { ...prev, name } : prev));
        setConversations((prev) =>
          prev.map((c) =>
            c.id === activeConversation.id ? { ...c, name } : c,
          ),
        );
      } catch (err) {
        errMsg(err, 'Không thể đổi tên nhóm');
        throw err;
      }
    },
    [activeConversation, errMsg],
  );

  const createGroupConversation = useCallback(
    async (name: string, memberAccountIds: number[]) => {
      try {
        const conv = await chatService.createGroupConversation({
          name: name.trim(),
          memberAccountIds,
        });
        await fetchConversations();
        await selectConversation(conv);
        return conv;
      } catch (err) {
        errMsg(err, 'Không thể tạo nhóm chat');
        throw err;
      }
    },
    [fetchConversations, selectConversation, errMsg],
  );

  const startPrivateConversation = useCallback(
    async (accountId: number) => {
      try {
        const conv = await chatService.openPrivateConversation(accountId);
        await fetchConversations();
        await selectConversation(conv);
        return conv;
      } catch (err) {
        errMsg(err, 'Không thể bắt đầu trò chuyện');
        throw err;
      }
    },
    [fetchConversations, selectConversation, errMsg],
  );

  // ═══════════════════════════════════════════════════════════
  // HANDLERS — tin nhắn
  // ═══════════════════════════════════════════════════════════
  const deleteMessage = useCallback(
    async (messageId: number) => {
      try {
        await chatService.deleteMessage(messageId);
        setMessages((prev) =>
          prev.map((m) => (m.id === messageId ? { ...m, isDeleted: true } : m)),
        );
      } catch (err) {
        errMsg(err, 'Xoá tin nhắn thất bại');
        throw err;
      }
    },
    [errMsg],
  );

  const editMessage = useCallback(
    async (messageId: number, content: string) => {
      try {
        const updated = await chatService.editMessage(messageId, content);
        setMessages((prev) =>
          prev.map((m) => (m.id === messageId ? updated : m)),
        );
        return updated;
      } catch (err) {
        errMsg(err, 'Sửa tin nhắn thất bại');
        throw err;
      }
    },
    [errMsg],
  );

  // ═══════════════════════════════════════════════════════════
  // HANDLERS — tuỳ chọn riêng của user
  // ═══════════════════════════════════════════════════════════
  const handlePinConversation = useCallback(
    async (convId: number, pinned: boolean) => {
      try {
        await chatService.pinConversation(convId, pinned);
        setConversations((prev) =>
          prev.map((c) => (c.id === convId ? { ...c, isPinned: pinned } : c)),
        );
      } catch (err) {
        errMsg(err, 'Thao tác thất bại');
        throw err;
      }
    },
    [errMsg],
  );

  const handleMuteConversationByUser = useCallback(
    async (convId: number, muted: boolean) => {
      try {
        await chatService.muteConversationNotification(convId, muted);
        setConversations((prev) =>
          prev.map((c) =>
            c.id === convId ? { ...c, isMutedByUser: muted } : c,
          ),
        );
      } catch (err) {
        errMsg(err, 'Thao tác thất bại');
        throw err;
      }
    },
    [errMsg],
  );

  const handleArchiveConversation = useCallback(
    async (convId: number, archived: boolean) => {
      try {
        await chatService.archiveConversation(convId, archived);
        setConversations((prev) =>
          prev.map((c) =>
            c.id === convId ? { ...c, isArchived: archived } : c,
          ),
        );
      } catch (err) {
        errMsg(err, 'Thao tác thất bại');
        throw err;
      }
    },
    [errMsg],
  );

  const getCurrentUserRole = useCallback((): ParticipantRole | null => {
    const me = participants.find((p) => p.account?.accountId === currentUserId);
    return me?.roleInConversation ?? null;
  }, [participants, currentUserId]);

  return {
    // state
    conversations,
    activeConversation,
    messages,
    participants,
    currentParticipant,
    typingUsers,
    readReceipts,
    loading,
    loadingMessages,
    loadingMore,
    hasMoreMessages,
    totalUnread,
    currentUserId,
    // nav
    selectConversation,
    closeConversation,
    fetchConversations,
    fetchMessages,
    fetchConversationDetail,
    loadOlderMessages,
    // messages
    sendMessage,
    sendTyping,
    editMessage,
    deleteMessage,
    // conversation
    createGroupConversation,
    startPrivateConversation,
    handleUpdateName,
    handleUpdateMessagePermission,
    handleAddParticipants,
    handleRemoveMember,
    // members
    handleGrantRole,
    handleRevokeRole,
    handleMuteMember,
    handleUnmuteMember,
    handleBanMember,
    handleUnbanMember,
    handleTransferOwnership,
    // preferences
    handlePinConversation,
    handleMuteConversationByUser,
    handleArchiveConversation,
    // helpers
    getCurrentUserRole,
  };
};

export default useChat;