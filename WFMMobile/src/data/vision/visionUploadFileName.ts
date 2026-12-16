import { Platform } from 'react-native';
import * as FileSystem from 'expo-file-system/legacy';

/**
 * Expo ImagePicker (especially Android with quality compression) copies the photo to
 * cache as {@code 61.jpg}. Those generated cache names are last-resort only — they
 * must never be replaced with evidenceGroups[].sampleImage, or filename validation
 * would always pass.
 */
export function isGeneratedPickerFileName(name: string | null | undefined): boolean {
    if (!name || !name.trim()) return true;
    const leaf = name.trim().split(/[\\/]/).pop() ?? '';
    if (!leaf || leaf === '.') return true;
    if (/^\d+\.(jpe?g|png|webp|heic|gif|bmp)$/i.test(leaf)) return true;
    return /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}(\.[a-z0-9]+)?$/i.test(
        leaf,
    );
}

function leafName(value: string | null | undefined): string {
    if (!value) return '';
    try {
        const path = value.split('?')[0] ?? value;
        return decodeURIComponent(path.split(/[\\/]/).pop() ?? '').trim();
    } catch {
        return value.split(/[\\/]/).pop()?.trim() ?? '';
    }
}

/** Same sanitising the backend applies before writing {@code {uuid}_{name}}. */
export function sanitizeStorageFileName(name: string): string {
    const leaf = leafName(name) || 'upload.jpg';
    return leaf.replace(/[^a-zA-Z0-9._-]/g, '_');
}

/**
 * Resolve the actual filename the technician selected or captured.
 * Never substitutes the expected sampleImage — that would make mock AI always pass.
 */
export function resolveUploadFileName(options: {
    uri: string;
    preferred?: string | null;
    fallback: string;
}): string {
    const preferred = leafName(options.preferred ?? '');
    if (preferred && !isGeneratedPickerFileName(preferred)) {
        return preferred;
    }
    const fromUri = leafName(options.uri);
    if (fromUri && fromUri.includes('.') && !isGeneratedPickerFileName(fromUri)) {
        return fromUri;
    }
    // Expo ImagePicker with quality compression copies to cache as 61.jpg and often
    // reports that as fileName. Never persist that cache leaf — it is not the file
    // the technician selected.
    return options.fallback || `photo_${Date.now()}.jpg`;
}

function randomUuid(): string {
    const cryptoObj = globalThis.crypto as { randomUUID?: () => string } | undefined;
    if (cryptoObj?.randomUUID) {
        return cryptoObj.randomUUID();
    }
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (ch) => {
        const n = (Math.random() * 16) | 0;
        const v = ch === 'x' ? n : (n & 0x3) | 0x8;
        return v.toString(16);
    });
}

/**
 * Copy to {@code {uuid}_{sanitizedName}} so React Native FormData/fetch, which often
 * uses the URI leaf as Content-Disposition filename, still sends the actual name.
 */
export async function copyUriWithFileName(uri: string, fileName: string): Promise<string> {
    if (Platform.OS === 'web') return uri;
    if (
        uri.startsWith('data:') ||
        uri.startsWith('http://') ||
        uri.startsWith('https://')
    ) {
        return uri;
    }
    const dir = FileSystem.cacheDirectory;
    if (!dir) return uri;
    const dest = `${dir}${randomUuid()}_${sanitizeStorageFileName(fileName)}`;
    try {
        await FileSystem.copyAsync({ from: uri, to: dest });
        return dest;
    } catch {
        return uri;
    }
}
