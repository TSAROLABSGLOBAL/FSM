// Presentation Layer: Root Navigator
// Uses @react-navigation/native-stack (backed by react-native-screens,
// no Reanimated dependency — avoids the String→Boolean cast crash on RN 0.81)

import React, { useEffect, useState } from 'react';
import { View, ActivityIndicator, StyleSheet, AppState } from 'react-native';
import {
    NavigationContainer,
    createNavigationContainerRef,
    type NavigatorScreenParams,
} from '@react-navigation/native';
import { createNativeStackNavigator } from '@react-navigation/native-stack';
import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import { Ionicons } from '@expo/vector-icons';
import * as Notifications from 'expo-notifications';

import { useAuth } from './AuthContext';

// ─── Screen imports ─────────────────────────────────────────────────────────
import LoginScreen from '../screens/auth/LoginScreen';
import RegisterScreen from '../screens/auth/RegisterScreen';
import TaskListScreen from '../screens/technician/TaskListScreen';
import TaskDetailScreen from '../screens/technician/TaskDetailScreen';
import TaskMapScreen from '../screens/technician/TaskMapScreen';
import ProfileScreen from '../screens/shared/ProfileScreen';
import EditProfileScreen from '../screens/shared/EditProfileScreen';
import NotificationsScreen from '../screens/shared/NotificationsScreen';
import AdminUsersScreen from '../screens/admin/AdminUsersScreen';
import ManagerTeamScreen from '../screens/manager/ManagerTeamScreen';
import { taskService } from '../../data/api/taskService';
import { notificationService } from '../../data/api/notificationService';
import type { Task } from '../../domain/entities/Task';
import { NotificationUnreadProvider } from './NotificationUnreadContext';

// ─── Navigation types (ref targets logged-in tab roots + nested stacks) ───────
type TasksStackParamList = {
    TaskList: undefined;
    TaskDetail: { task: Task; hydrateTaskFromApi?: boolean };
};

type ProfileStackParamList = {
    ProfileView: undefined;
    EditProfile: undefined;
};

/** Tab navigator param list shared across technician / manager / admin shells. */
type MainTabParamList = {
    'My Tasks': NavigatorScreenParams<TasksStackParamList>;
    'All Tasks': NavigatorScreenParams<TasksStackParamList>;
    Team: undefined;
    Users: undefined;
    Map: { routeTaskId?: string; routeTask?: Task; routeRequestId?: number } | undefined;
    Alerts: undefined;
    Profile: NavigatorScreenParams<ProfileStackParamList>;
};

// ─── Stack / Tab Navigators ──────────────────────────────────────────────────
const AuthStack = createNativeStackNavigator();
const TasksStack = createNativeStackNavigator();
const ProfileStack = createNativeStackNavigator();
const TechTab = createBottomTabNavigator();
const ManagerTab = createBottomTabNavigator();
const AdminTab = createBottomTabNavigator();
const navigationRef = createNavigationContainerRef<MainTabParamList>();

function logPushEvent(tag: 'received' | 'opened' | 'last_response', notification: Notifications.Notification) {
    if (!__DEV__) return;
    const content = notification.request?.content;
    const data = (content?.data ?? {}) as Record<string, any>;
    const event = String(data?.event ?? 'unknown');
    const isTestPush = event === 'push_test';
    const pushType = isTestPush ? 'test' : 'real';
    console.log(`[push][${pushType}][${tag}]`, {
        event,
        title: content?.title,
        body: content?.body,
        data,
    });
}

function getTasksTabNameForRole(role: string | null): 'My Tasks' | 'All Tasks' {
    return role === 'technician' ? 'My Tasks' : 'All Tasks';
}

// ─── Tab bar icon helper ─────────────────────────────────────────────────────
function tabIcon(name: keyof typeof Ionicons.glyphMap) {
    return ({ color, size }: { color: string; size: number }) => (
        <Ionicons name={name} size={size} color={color} />
    );
}

const TAB_SCREEN_OPTIONS = {
    headerShown: false,
    tabBarActiveTintColor: '#F97316',
    tabBarInactiveTintColor: '#9CA3AF',
    tabBarStyle: { backgroundColor: '#fff', borderTopColor: '#F3F4F6', height: 60, paddingBottom: 8 },
} as const;

const STACK_OPTIONS = { headerShown: false } as const;

function alertsTabOptions(unreadCount: number) {
    return {
        tabBarIcon: tabIcon('notifications-outline'),
        tabBarBadge: unreadCount > 0 ? unreadCount : undefined,
        tabBarBadgeStyle: {
            backgroundColor: '#F97316',
            color: '#ffffff',
            fontSize: 11,
            fontWeight: '800',
            minWidth: 18,
            height: 18,
            lineHeight: 18,
        },
    } as const;
}

// ─── Auth flow ────────────────────────────────────────────────────────────────
function AuthNavigator() {
    return (
        <AuthStack.Navigator screenOptions={STACK_OPTIONS}>
            <AuthStack.Screen name="Login" component={LoginScreen} />
            <AuthStack.Screen name="Register" component={RegisterScreen} />
        </AuthStack.Navigator>
    );
}

// ─── Tasks nested stack (list → detail) ──────────────────────────────────────
function TasksNavigator() {
    return (
        <TasksStack.Navigator screenOptions={STACK_OPTIONS}>
            <TasksStack.Screen name="TaskList" component={TaskListScreen} />
            <TasksStack.Screen name="TaskDetail" component={TaskDetailScreen} />
        </TasksStack.Navigator>
    );
}

// ─── Profile stack (view → edit) ─────────────────────────────────────────────
function ProfileNavigator() {
    return (
        <ProfileStack.Navigator screenOptions={STACK_OPTIONS}>
            <ProfileStack.Screen name="ProfileView" component={ProfileScreen} />
            <ProfileStack.Screen name="EditProfile" component={EditProfileScreen} />
        </ProfileStack.Navigator>
    );
}

// ─── Technician tabs ──────────────────────────────────────────────────────────
function TechnicianNavigator({ unreadCount }: { unreadCount: number }) {
    return (
        <TechTab.Navigator screenOptions={TAB_SCREEN_OPTIONS}>
            <TechTab.Screen
                name="My Tasks"
                component={TasksNavigator}
                options={{ tabBarIcon: tabIcon('list-outline') }}
            />
            <TechTab.Screen
                name="Map"
                component={TaskMapScreen}
                options={{ tabBarIcon: tabIcon('map-outline') }}
            />
            <TechTab.Screen
                name="Alerts"
                component={NotificationsScreen}
                options={alertsTabOptions(unreadCount)}
            />
            <TechTab.Screen
                name="Profile"
                component={ProfileNavigator}
                options={{ tabBarIcon: tabIcon('person-outline') }}
            />
        </TechTab.Navigator>
    );
}

// ─── Manager tabs ─────────────────────────────────────────────────────────────
function ManagerNavigator({ unreadCount }: { unreadCount: number }) {
    return (
        <ManagerTab.Navigator screenOptions={TAB_SCREEN_OPTIONS}>
            <ManagerTab.Screen
                name="Team"
                component={ManagerTeamScreen}
                options={{ tabBarIcon: tabIcon('people-outline') }}
            />
            <ManagerTab.Screen
                name="All Tasks"
                component={TasksNavigator}
                options={{ tabBarIcon: tabIcon('list-outline') }}
            />
            <ManagerTab.Screen
                name="Alerts"
                component={NotificationsScreen}
                options={alertsTabOptions(unreadCount)}
            />
            <ManagerTab.Screen
                name="Profile"
                component={ProfileNavigator}
                options={{ tabBarIcon: tabIcon('person-outline') }}
            />
        </ManagerTab.Navigator>
    );
}

// ─── Admin tabs ───────────────────────────────────────────────────────────────
function AdminNavigator({ unreadCount }: { unreadCount: number }) {
    return (
        <AdminTab.Navigator screenOptions={TAB_SCREEN_OPTIONS}>
            <AdminTab.Screen
                name="Users"
                component={AdminUsersScreen}
                options={{ tabBarIcon: tabIcon('people-circle-outline') }}
            />
            <AdminTab.Screen
                name="All Tasks"
                component={TasksNavigator}
                options={{ tabBarIcon: tabIcon('list-outline') }}
            />
            <AdminTab.Screen
                name="Alerts"
                component={NotificationsScreen}
                options={alertsTabOptions(unreadCount)}
            />
            <AdminTab.Screen
                name="Profile"
                component={ProfileNavigator}
                options={{ tabBarIcon: tabIcon('person-outline') }}
            />
        </AdminTab.Navigator>
    );
}

// ─── Root: role-based branch ──────────────────────────────────────────────────
export default function RootNavigator() {
    const { session, role, isLoading, user } = useAuth();
    const [navReady, setNavReady] = useState(false);
    const [unreadCount, setUnreadCount] = useState(0);
    const handledNotificationResponseIdsRef = React.useRef(new Set<string>());

    const refreshUnreadCount = React.useCallback(async () => {
        if (!session || !user?.id) {
            setUnreadCount(0);
            return;
        }

        try {
            const unread = await notificationService.getMyNotifications(user.id, true);
            setUnreadCount(unread.filter((item) => !item.read).length);
        } catch {
            setUnreadCount(0);
        }
    }, [session, user?.id]);

    useEffect(() => {
        refreshUnreadCount();
    }, [refreshUnreadCount]);

    useEffect(() => {
        if (!session) return;

        const sub = AppState.addEventListener('change', (state) => {
            if (state === 'active') {
                refreshUnreadCount();
            }
        });
        const timer = setInterval(refreshUnreadCount, 30000);

        return () => {
            sub.remove();
            clearInterval(timer);
        };
    }, [refreshUnreadCount, session]);

    useEffect(() => {
        if (!session) return;
        const sub = Notifications.addNotificationReceivedListener((n) => {
            logPushEvent('received', n);
            const content = n.request?.content;
            const data = (content?.data ?? {}) as Record<string, any>;
            notificationService
                .addLocalFromPush({
                    event: String(data?.event ?? 'push_notification'),
                    title: content?.title,
                    body: content?.body,
                    data,
                    notificationId: n.request.identifier,
                    userId: user?.id,
                })
                .finally(() => refreshUnreadCount());
        });
        return () => sub.remove();
    }, [refreshUnreadCount, session?.accessToken, user?.id]);

    useEffect(() => {
        if (!session || !navReady) return;

        const tasksTab = getTasksTabNameForRole(role);

        const openTaskFromNotification = async (taskId?: string) => {
            if (!taskId) return;
            const go = (params: TasksStackParamList['TaskDetail']) => {
                if (!navigationRef.isReady()) return;
                navigationRef.navigate(tasksTab, { screen: 'TaskDetail', params });
            };
            try {
                const task = await taskService.getTaskById(taskId);
                go({ task });
            } catch {
                const now = new Date().toISOString();
                go({
                    task: {
                        id: taskId,
                        title: taskId,
                        status: 'unassigned',
                        priority: 'medium',
                        createdAt: now,
                        updatedAt: now,
                    },
                    hydrateTaskFromApi: true,
                });
            }
        };

        const handleResponse = (response: Notifications.NotificationResponse) => {
            const responseId = response.notification.request.identifier;
            if (responseId && handledNotificationResponseIdsRef.current.has(responseId)) return;
            if (responseId) handledNotificationResponseIdsRef.current.add(responseId);
            const data = response.notification.request.content.data as Record<string, any> | undefined;
            const content = response.notification.request.content;
            const taskId = (data?.task_id ?? data?.taskId) as string | undefined;
            logPushEvent('opened', response.notification);
            notificationService
                .addLocalFromPush({
                    event: String(data?.event ?? 'push_notification'),
                    title: content?.title,
                    body: content?.body,
                    data,
                    notificationId: responseId,
                    userId: user?.id,
                })
                .finally(() => refreshUnreadCount());
            if (__DEV__) console.log('[push][opened] action', response.actionIdentifier);
            openTaskFromNotification(taskId);
        };

        Notifications.getLastNotificationResponseAsync()
            .then((resp) => {
                if (resp) {
                    logPushEvent('last_response', resp.notification);
                    handleResponse(resp);
                }
            })
            .catch(() => {});

        const sub = Notifications.addNotificationResponseReceivedListener(handleResponse);
        return () => sub.remove();
    }, [refreshUnreadCount, session?.accessToken, role, navReady, user?.id]);

    if (isLoading) {
        return (
            <View style={styles.loader}>
                <ActivityIndicator size="large" color="#F97316" />
            </View>
        );
    }

    return (
        <NotificationUnreadProvider unreadCount={unreadCount} refreshUnreadCount={refreshUnreadCount}>
            <NavigationContainer ref={navigationRef} onReady={() => setNavReady(true)}>
                {!session ? (
                    <AuthNavigator />
                ) : role === 'admin' ? (
                    <AdminNavigator unreadCount={unreadCount} />
                ) : role === 'manager' ? (
                    <ManagerNavigator unreadCount={unreadCount} />
                ) : (
                    <TechnicianNavigator unreadCount={unreadCount} />
                )}
            </NavigationContainer>
        </NotificationUnreadProvider>
    );
}

const styles = StyleSheet.create({
    loader: { flex: 1, justifyContent: 'center', alignItems: 'center', backgroundColor: '#fff' },
});
