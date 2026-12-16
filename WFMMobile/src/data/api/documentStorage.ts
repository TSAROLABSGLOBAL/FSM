// Save downloaded task documents to Photos (media) or Downloads / Files (documents).

import AsyncStorage from '@react-native-async-storage/async-storage';
import { Platform } from 'react-native';
import * as FileSystem from 'expo-file-system/legacy';
import { StorageAccessFramework } from 'expo-file-system/legacy';
import * as MediaLibrary from 'expo-media-library';
import {
    downloadDocumentToCache,
    getDocumentAuthHeaders,
    guessDocumentMimeType,
    isProtectedDocumentUrl,
    resolveAbsoluteDocumentUrl,
} from './taskService';

const DOWNLOADS_SAF_KEY = 'wfm_downloads_saf_directory_uri';

export type SaveDestination = 'photos' | 'files';

export function classifySaveDestination(filename: string, documentType?: string): SaveDestination {
    const type = (documentType ?? '').toLowerCase();
    if (type === 'photo' || type === 'video') return 'photos';
    const mime = guessDocumentMimeType(filename);
    if (mime.startsWith('image/') || mime.startsWith('video/')) return 'photos';
    return 'files';
}

async function ensureMediaLibraryPermission(): Promise<void> {
    const current = await MediaLibrary.getPermissionsAsync();
    if (current.granted) return;
    const requested = await MediaLibrary.requestPermissionsAsync();
    if (!requested.granted) {
        throw new Error('Photo library permission is required to save images and videos.');
    }
}

async function saveToPhotos(localUri: string): Promise<void> {
    await ensureMediaLibraryPermission();
    await MediaLibrary.saveToLibraryAsync(localUri);
}

async function getAndroidDownloadsDirectoryUri(): Promise<string> {
    const stored = await AsyncStorage.getItem(DOWNLOADS_SAF_KEY);
    if (stored) return stored;

    const downloadsRoot = StorageAccessFramework.getUriForDirectoryInRoot('Download');
    const result = await StorageAccessFramework.requestDirectoryPermissionsAsync(downloadsRoot);
    if (!result.granted || !result.directoryUri) {
        throw new Error('Allow access to Downloads to save documents.');
    }
    await AsyncStorage.setItem(DOWNLOADS_SAF_KEY, result.directoryUri);
    return result.directoryUri;
}

async function saveToAndroidDownloads(localUri: string, filename: string): Promise<void> {
    const parentUri = await getAndroidDownloadsDirectoryUri();
    const mimeType = guessDocumentMimeType(filename);
    const baseName = filename.includes('.')
        ? filename.slice(0, filename.lastIndexOf('.'))
        : filename;
    const destUri = await StorageAccessFramework.createFileAsync(parentUri, baseName, mimeType);
    await FileSystem.copyAsync({ from: localUri, to: destUri });
}

async function saveToIosFiles(localUri: string, filename: string): Promise<void> {
    const docDir = FileSystem.documentDirectory;
    if (!docDir) {
        throw new Error('Document storage is unavailable on this device.');
    }
    const safeName = filename.replace(/[^a-zA-Z0-9._-]/g, '_');
    const dest = `${docDir}${safeName}`;
    await FileSystem.copyAsync({ from: localUri, to: dest });
}

function saveToWebBrowser(url: string, filename: string, headers: Record<string, string>): Promise<void> {
    return fetch(resolveAbsoluteDocumentUrl(url), { headers }).then(async (response) => {
        if (!response.ok) throw new Error(`Download failed (${response.status})`);
        const blob = await response.blob();
        const objectUrl = URL.createObjectURL(blob);
        const anchor = document.createElement('a');
        anchor.href = objectUrl;
        anchor.download = filename;
        anchor.click();
        URL.revokeObjectURL(objectUrl);
    });
}

export interface SaveDocumentResult {
    destination: SaveDestination;
    message: string;
}

/** Download from API (if needed) and save to Photos or device Files/Downloads. */
export async function saveDocumentToDevice(
    url: string,
    filename: string,
    documentType?: string,
): Promise<SaveDocumentResult> {
    const destination = classifySaveDestination(filename, documentType);

    if (Platform.OS === 'web') {
        const headers = await getDocumentAuthHeaders();
        await saveToWebBrowser(url, filename, headers);
        return { destination, message: `Downloaded ${filename} to your browser downloads folder.` };
    }

    const localUri = isProtectedDocumentUrl(url)
        ? await downloadDocumentToCache(url, filename)
        : url.startsWith('file://')
          ? url
          : await downloadDocumentToCache(url, filename);

    if (destination === 'photos') {
        await saveToPhotos(localUri);
        return {
            destination,
            message: `Saved to Photos (Gallery): ${filename}`,
        };
    }

    if (Platform.OS === 'android') {
        await saveToAndroidDownloads(localUri, filename);
        return {
            destination,
            message: `Saved to Downloads: ${filename}`,
        };
    }

    await saveToIosFiles(localUri, filename);
    return {
        destination,
        message: `Saved to Files (On My iPhone → wfmMobile): ${filename}`,
    };
}
