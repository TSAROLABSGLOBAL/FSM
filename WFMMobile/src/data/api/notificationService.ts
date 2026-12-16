// Notification API Service
// Talks to notification_service for sending and retrieving notifications

import { getAuthenticatedUserId, notificationApiClient, isMockMode } from './apiClient';
import AsyncStorage from '@react-native-async-storage/async-storage';

export interface Notification {
    id: string;
    event: string;
    title: string;
    message: string;
    read: boolean;
    createdAt: string;
    data?: Record<string, any>;
}

const LOCAL_NOTIFICATIONS_KEY = 'wfm_local_push_notifications';

function localNotificationsKey(userId?: string): string {
    return userId ? `${LOCAL_NOTIFICATIONS_KEY}:${userId}` : LOCAL_NOTIFICATIONS_KEY;
}

function notificationDedupeKey(item: Notification): string | null {
    const data = item.data ?? {};
    const sharedId = data.notification_id ?? data.notificationId;
    if (sharedId) return `notification:${String(sharedId)}`;

    const taskId = data.task_id ?? data.taskId ?? '';
    const event = item.event ?? data.event ?? '';
    const title = item.title ?? data.title ?? '';
    const message = item.message ?? data.message ?? '';
    const key = [event, taskId, title, message].map((part) => String(part).trim().toLowerCase()).join('|');
    return key.replace(/\|/g, '').length > 0 ? `event:${key}` : item.id ? `id:${item.id}` : null;
}

function uniqueNotifications(items: Notification[]): Notification[] {
    const seen = new Set<string>();
    return items.filter((item) => {
        const key = notificationDedupeKey(item) ?? item.id ?? `${item.event}:${item.createdAt}:${item.message}`;
        if (seen.has(key)) return false;
        seen.add(key);
        return true;
    });
}

type NotificationEvent =
    | 'task_assigned'
    | 'task_completed'
    | 'task_failed'
    | 'process_completed'
    | 'order_completed'
    /** Dev: verify Expo/FCM without task assignment (recipient must match JWT user). */
    | 'push_test';

async function resolveNotificationUserId(userId: string): Promise<string> {
    const fromToken = await getAuthenticatedUserId();
    return fromToken ?? userId;
}

export const notificationService = {
    _toErrorMessage(e: any, fallback: string): string {
        const detail = e?.response?.data?.detail;
        if (typeof detail === 'string' && detail.trim()) return detail;
        if (Array.isArray(detail)) {
            return detail
                .map((d) => (typeof d === 'string' ? d : d?.msg || JSON.stringify(d)))
                .join('; ');
        }
        if (detail && typeof detail === 'object') {
            try {
                return JSON.stringify(detail);
            } catch {
                // ignore
            }
        }
        if (typeof e?.message === 'string' && e.message.trim()) return e.message;
        return fallback;
    },
    async send(
        event: NotificationEvent,
        recipients: string[],
        data: Record<string, any>,
        channels: ('email' | 'sms' | 'in_app' | 'push')[] = ['in_app'],
    ): Promise<void> {
        try {
            await notificationApiClient.post('/api/v1/notifications/send', {
                event,
                recipients,
                data,
                channels,
            });
        } catch {
            // Notification failures should not block the main workflow
            console.warn('Failed to send notification', event);
        }
    },

    async getMyNotifications(userId: string, unreadOnly = false): Promise<Notification[]> {
        const resolvedUserId = await resolveNotificationUserId(userId);
        const local = await this.getLocalNotifications(unreadOnly, resolvedUserId);
        try {
            const resp = await notificationApiClient.get<{ notifications: any[]; count: number }>(
                `/api/v1/notifications/user/${resolvedUserId}`,
                { params: { unread_only: unreadOnly } },
            );
            const remote = (resp.data.notifications ?? []).map((n: any) => ({
                id: n.id ?? n._id,
                event: n.event,
                title: n.title ?? '',
                message: n.message ?? '',
                read: n.read ?? false,
                createdAt: n.created_at,
                data: n.data,
            }));
            return uniqueNotifications([...remote, ...local]);
        } catch (e) {
            if (local.length > 0) return local;
            throw e;
        }
    },

    async getLocalNotifications(unreadOnly = false, userId?: string): Promise<Notification[]> {
        try {
            const raw = await AsyncStorage.getItem(localNotificationsKey(userId));
            const items: Notification[] = raw ? JSON.parse(raw) : [];
            return unreadOnly ? items.filter((n) => !n.read) : items;
        } catch {
            return [];
        }
    },

    async addLocalFromPush(push: {
        event?: string;
        title?: string | null;
        body?: string | null;
        data?: Record<string, any>;
        notificationId?: string;
        userId?: string;
    }): Promise<void> {
        const data = push.data ?? {};
        const createdAt = new Date().toISOString();
        const taskId = data.task_id ?? data.taskId;
        const event = String(push.event ?? data.event ?? 'push_notification');
        const title = String(push.title ?? data.title ?? 'Notification');
        const message = String(push.body ?? data.message ?? '');
        const id =
            data.notification_id ??
            data.notificationId ??
            push.notificationId ??
            `push:${event}:${taskId ?? `${title}:${message}`}`;
        const item: Notification = {
            id: String(id),
            event,
            title,
            message,
            read: false,
            createdAt,
            data,
        };
        try {
            const existing = await this.getLocalNotifications(false, push.userId);
            await AsyncStorage.setItem(localNotificationsKey(push.userId), JSON.stringify(uniqueNotifications([item, ...existing]).slice(0, 100)));
        } catch {
            // Local alert history is best-effort only.
        }
    },

    async markRead(notificationId: string, userId?: string): Promise<void> {
        this.updateLocalReadState(notificationId, true, userId).catch(() => { });
        try {
            await notificationApiClient.post(`/api/v1/notifications/mark-read/${notificationId}`);
        } catch {
            console.warn('Failed to mark notification read');
        }
    },

    async markUnread(notificationId: string, userId?: string): Promise<void> {
        this.updateLocalReadState(notificationId, false, userId).catch(() => { });
        try {
            await notificationApiClient.post(`/api/v1/notifications/mark-unread/${notificationId}`);
        } catch {
            console.warn('Failed to mark notification unread');
        }
    },

    async markAllRead(userId: string): Promise<void> {
        const resolvedUserId = await resolveNotificationUserId(userId);
        this.markAllLocalRead(resolvedUserId).catch(() => { });
        try {
            await notificationApiClient.post(`/api/v1/notifications/user/${resolvedUserId}/mark-all-read`);
        } catch {
            console.warn('Failed to mark all notifications read');
        }
    },

    async clearAll(userId: string): Promise<void> {
        const resolvedUserId = await resolveNotificationUserId(userId);
        AsyncStorage.removeItem(localNotificationsKey(resolvedUserId)).catch(() => { });
        try {
            await notificationApiClient.delete(`/api/v1/notifications/user/${resolvedUserId}`);
        } catch {
            console.warn('Failed to clear notifications');
        }
    },

    async updateLocalReadState(notificationId: string, read: boolean, userId?: string): Promise<void> {
        const items = await this.getLocalNotifications(false, userId);
        await AsyncStorage.setItem(
            localNotificationsKey(userId),
            JSON.stringify(items.map((n) => (n.id === notificationId ? { ...n, read } : n))),
        );
    },

    async markAllLocalRead(userId?: string): Promise<void> {
        const items = await this.getLocalNotifications(false, userId);
        await AsyncStorage.setItem(localNotificationsKey(userId), JSON.stringify(items.map((n) => ({ ...n, read: true }))));
    },

    /** Register this device for Expo push (authenticated user from JWT). */
    async registerPushToken(expoPushToken: string, platform: string): Promise<void> {
        if (isMockMode()) return;
        const maxAttempts = 3;
        let lastErr: any;
        for (let attempt = 0; attempt < maxAttempts; attempt++) {
            try {
                await notificationApiClient.post('/api/v1/notifications/push/register', {
                    expo_push_token: expoPushToken,
                    platform,
                });
                console.log('[push] token registered with notification service');
                return;
            } catch (e: any) {
                lastErr = e;
                const status = e?.response?.status;
                const retryable =
                    status == null ||
                    status === 408 ||
                    status === 425 ||
                    status === 429 ||
                    (status >= 500 && status < 600);
                if (!retryable || attempt === maxAttempts - 1) {
                    console.warn('[push] register failed', e);
                    const detail = e?.response?.data?.detail;
                    const msg =
                        typeof detail === 'string'
                            ? detail
                            : detail != null
                                ? JSON.stringify(detail)
                                : (e?.message ?? 'Push register failed');
                    throw new Error(msg);
                }
                await new Promise((r) => setTimeout(r, 400 * 2 ** attempt));
            }
        }
        throw lastErr;
    },

    /** Deactivate all push tokens for this user (call before logout while JWT is valid). */
    async unregisterPushTokens(): Promise<void> {
        if (isMockMode()) return;
        try {
            await notificationApiClient.post('/api/v1/notifications/push/unregister');
        } catch (e) {
            console.warn('[push] unregister failed', e);
        }
    },

    /**
     * Send a generic push + in-app row to this user (logged-in technician’s JWT).
     * Use to validate delivery without manager assignment flows.
     */
    async requestTestPush(userId: string): Promise<void> {
        if (isMockMode()) {
            throw new Error('Test push requires real API mode (not EXPO_PUBLIC_USE_MOCK).');
        }
        const resolvedUserId = await resolveNotificationUserId(userId);
        try {
            if (__DEV__) {
                console.log('[push] sending test push', { userId: resolvedUserId, channels: ['in_app', 'push'] });
            }
            const resp = await notificationApiClient.post('/api/v1/notifications/send', {
                event: 'push_test',
                recipients: [resolvedUserId],
                data: {
                    tenant_id: 'default',
                    title: 'WFM test alert',
                    message: 'Generic push test — does not require a task assignment.',
                },
                channels: ['in_app', 'push'],
            });
            const push = resp.data?.results?.push ?? resp.data?.push;
            if (push) {
                const status = String(push.status ?? '');
                const ok = status === 'sent';
                if (!ok) {
                    const reason =
                        status === 'no_tokens'
                            ? 'No active push token is registered for this user. Tap Enable notifications and try again.'
                            : status === 'mocked'
                                ? 'Backend push mock mode is enabled. Set EXPO_PUSH_MOCK=false and restart WFMBackend.'
                            : push.error ?? `Push delivery status: ${status || 'unknown'}`;
                    throw new Error(reason);
                }
            }
            if (__DEV__) {
                console.log('[push] test push API accepted', {
                    status: resp.status,
                    event: 'push_test',
                    recipient: resolvedUserId,
                    push,
                });
            }
        } catch (e: any) {
            if (__DEV__) {
                console.warn('[push] test push API failed', e?.response?.data ?? e?.message ?? e);
            }
            throw new Error(this._toErrorMessage(e, 'Failed to send test push.'));
        }
    },
};
