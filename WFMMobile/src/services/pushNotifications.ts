/**
 * Expo push: permission, token, and backend registration (technicians).
 */
import * as Notifications from 'expo-notifications';
import Constants from 'expo-constants';
import { Platform } from 'react-native';
import { notificationService } from '../data/api/notificationService';

export const PUSH_CHANNEL_ID = 'wfm_alerts_v3';

Notifications.setNotificationHandler({
    handleNotification: async () => ({
        shouldShowAlert: true,
        shouldPlaySound: true,
        shouldSetBadge: true,
        shouldShowBanner: true,
        shouldShowList: true,
    }),
});

function resolveProjectId(): string | undefined {
    return (
        Constants.expoConfig?.extra?.eas?.projectId ??
        (Constants as { easConfig?: { projectId?: string } }).easConfig?.projectId
    );
}

function isAndroidExpoGo(): boolean {
    const appOwnership = (Constants as { appOwnership?: string }).appOwnership;
    const executionEnvironment = (
        Constants as { executionEnvironment?: string }
    ).executionEnvironment;
    const isExpoGoRuntime =
        appOwnership === 'expo' || executionEnvironment === 'storeClient';
    return Platform.OS === 'android' && isExpoGoRuntime;
}

async function ensureAndroidNotificationChannel(): Promise<void> {
    if (Platform.OS !== 'android') return;
    const config = {
        name: 'WFM Alerts',
        importance: Notifications.AndroidImportance.MAX,
        vibrationPattern: [0, 250, 250, 250],
        lightColor: '#F97316',
        lockscreenVisibility: Notifications.AndroidNotificationVisibility.PUBLIC,
        enableVibrate: true,
        enableLights: true,
        sound: 'default',
        showBadge: true,
    };
    await Notifications.setNotificationChannelAsync(PUSH_CHANNEL_ID, config);
    await Notifications.setNotificationChannelAsync('default', config);
}

/**
 * Request permission, obtain Expo push token, POST /push/register.
 * No-op on web or when EXPO_PUBLIC_DISABLE_PUSH=true.
 */
export async function registerTechnicianPushToken(): Promise<void> {
    if (Platform.OS === 'web') return;
    if (process.env.EXPO_PUBLIC_DISABLE_PUSH === 'true') return;
    if (isAndroidExpoGo()) {
        const msg =
            'Android push is not supported in Expo Go (SDK 53+). Install the development build APK.';
        console.warn('[push]', msg);
        throw new Error(msg);
    }
    await ensureAndroidNotificationChannel();

    const { status: existing } = await Notifications.getPermissionsAsync();
    let final = existing;
    if (existing !== 'granted') {
        const { status } = await Notifications.requestPermissionsAsync();
        final = status;
    }
    if (final !== 'granted') {
        const msg = 'Notification permission denied. Enable notifications in Android settings.';
        console.warn('[push]', msg);
        throw new Error(msg);
    }

    let expoPushToken: string | undefined;
    try {
        const projectId = resolveProjectId();
        const res = projectId
            ? await Notifications.getExpoPushTokenAsync({ projectId })
            : await Notifications.getExpoPushTokenAsync();
        expoPushToken = res.data;
    } catch (e: any) {
        const hint =
            e?.message?.includes('FirebaseApp')
                ? ' FCM not ready: reinstall dev build with google-services.json, or use a Google Play emulator image.'
                : '';
        throw new Error((e?.message ?? 'Failed to get Expo push token') + hint);
    }

    const validExpoToken =
        expoPushToken?.startsWith('ExponentPushToken') ||
        expoPushToken?.startsWith('ExpoPushToken');
    if (!validExpoToken) {
        throw new Error('Invalid Expo push token from device.');
    }

    if (__DEV__) {
        console.log('[push] Expo push token (verify in push_tokens table):', expoPushToken);
    }

    await notificationService.registerPushToken(expoPushToken, Platform.OS);
}
