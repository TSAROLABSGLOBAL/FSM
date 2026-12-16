import { Image, Platform } from 'react-native';

/** Bundled demo images — avoids emulator gallery / MediaStore issues. */
const DEMO_ASSET_BY_PHOTO_TYPE: Partial<Record<string, number>> = {
    FIBER_CABINET: require('../../../assets/vision-demo/fiber-cabinet.jpg'),
    PREMISE: require('../../../assets/vision-demo/premise.jpg'),
    DROP_FIBER: require('../../../assets/vision-demo/drop-fiber.jpg'),
    CABLING_WIRING: require('../../../assets/vision-demo/cabling-wiring.jpg'),
    ONT_SERIAL_LABEL: require('../../../assets/vision-demo/ont-serial-label.jpg'),
    ONT_MOUNTED: require('../../../assets/vision-demo/ont-mounted.jpg'),
    POWER_METER: require('../../../assets/vision-demo/power-meter.jpg'),
    ACTIVATION_SCREEN: require('../../../assets/vision-demo/activation-screen.jpg'),
    REPAIR_DAMAGE_BEFORE: require('../../../assets/vision-demo/repair-damage-before.jpg'),
    REPAIR_COMPLETED_AFTER: require('../../../assets/vision-demo/repair-completed-after.jpg'),
    LEAK_DAMAGE_BEFORE: require('../../../assets/vision-demo/leak-damage-before.jpg'),
    LEAK_LOCATION_INSPECTION: require('../../../assets/vision-demo/leak-location-inspection.jpg'),
    LEAK_MITIGATION_IN_PROGRESS: require('../../../assets/vision-demo/leak-mitigation-in-progress.jpg'),
    LEAK_MITIGATION_COMPLETED: require('../../../assets/vision-demo/leak-mitigation-completed-after.jpg'),
};

const DEMO_FILE_NAME_BY_PHOTO_TYPE: Partial<Record<string, string>> = {
    FIBER_CABINET: 'fiber-cabinet.jpg',
    PREMISE: 'premise.jpg',
    DROP_FIBER: 'drop-fiber.jpg',
    CABLING_WIRING: 'cabling-wiring.jpg',
    ONT_SERIAL_LABEL: 'ont-serial-label.jpg',
    ONT_MOUNTED: 'ont-mounted.jpg',
    POWER_METER: 'power-meter.jpg',
    ACTIVATION_SCREEN: 'activation-screen.jpg',
    REPAIR_DAMAGE_BEFORE: 'repair-damage-before.jpg',
    REPAIR_COMPLETED_AFTER: 'repair-completed-after.jpg',
    LEAK_DAMAGE_BEFORE: 'leak-damage-before.jpg',
    LEAK_LOCATION_INSPECTION: 'leak-location-inspection.jpg',
    LEAK_MITIGATION_IN_PROGRESS: 'leak-mitigation-in-progress.jpg',
    LEAK_MITIGATION_COMPLETED: 'leak-mitigation-completed-after.jpg',
};

export function hasDemoSample(photoType: string): boolean {
    return photoType in DEMO_ASSET_BY_PHOTO_TYPE;
}

/** Metro serves bundled assets over http — convert to data: URI so multipart upload works on device. */
async function toUploadableUri(uri: string, mimeType: string): Promise<string> {
    if (Platform.OS === 'web' || (!uri.startsWith('http://') && !uri.startsWith('https://'))) {
        return uri;
    }
    const response = await fetch(uri);
    if (!response.ok) {
        throw new Error(`Could not load demo image from bundler (${response.status})`);
    }
    const blob = await response.blob();
    return await new Promise((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(String(reader.result));
        reader.onerror = () => reject(new Error('Could not read demo image bytes'));
        reader.readAsDataURL(blob);
    });
}

export async function resolveDemoSampleForUpload(
    photoType: string,
): Promise<{ uri: string; fileName: string; mimeType: string } | null> {
    const moduleId = DEMO_ASSET_BY_PHOTO_TYPE[photoType];
    const fileName = DEMO_FILE_NAME_BY_PHOTO_TYPE[photoType];
    if (moduleId == null || !fileName) {
        return null;
    }

    const resolved = Image.resolveAssetSource(moduleId);
    const rawUri = resolved?.uri;
    if (!rawUri) {
        return null;
    }

    const mimeType = fileName.endsWith('.png')
        ? 'image/png'
        : fileName.endsWith('.webp')
          ? 'image/webp'
          : 'image/jpeg';

    const uri = await toUploadableUri(rawUri, mimeType);
    return { uri, fileName, mimeType };
}
