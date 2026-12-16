import React, { createContext, useCallback, useContext, useMemo } from 'react';

type NotificationUnreadContextValue = {
    unreadCount: number;
    refreshUnreadCount: () => Promise<void>;
};

const NotificationUnreadContext = createContext<NotificationUnreadContextValue>({
    unreadCount: 0,
    refreshUnreadCount: async () => {},
});

export function NotificationUnreadProvider({
    children,
    unreadCount,
    refreshUnreadCount,
}: React.PropsWithChildren<NotificationUnreadContextValue>) {
    const refresh = useCallback(refreshUnreadCount, [refreshUnreadCount]);
    const value = useMemo(() => ({ unreadCount, refreshUnreadCount: refresh }), [refresh, unreadCount]);

    return (
        <NotificationUnreadContext.Provider value={value}>
            {children}
        </NotificationUnreadContext.Provider>
    );
}

export function useNotificationUnread() {
    return useContext(NotificationUnreadContext);
}
