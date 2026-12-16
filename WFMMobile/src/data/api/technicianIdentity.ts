import { User } from '../../domain/entities/User';
import { vendorService } from './vendorService';

const technicianIdCache = new Map<string, string>();

function normalizeEmail(email?: string): string {
    return (email ?? '').trim().toLowerCase();
}

function cacheKeyFor(user: User): string {
    return normalizeEmail(user.email) || user.id;
}

export async function resolveTechnicianTaskId(user?: User | null): Promise<string> {
    if (!user?.id) return '';
    if (user.role !== 'technician') return user.id;

    const cacheKey = cacheKeyFor(user);
    const cached = technicianIdCache.get(cacheKey);
    if (cached) return cached;

    const email = normalizeEmail(user.email);
    if (!email) return user.id;

    try {
        const technicians = await vendorService.getAllTechnicians();
        const match = technicians.find((tech) => normalizeEmail(tech.email) === email);
        const technicianId = match?.id || user.id;
        technicianIdCache.set(cacheKey, technicianId);
        return technicianId;
    } catch {
        return user.id;
    }
}
