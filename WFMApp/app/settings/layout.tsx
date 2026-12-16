'use client';

import { ProtectedRoute } from '@/components/protected-route';
import AppShell from '@/components/app-shell';
import Link from 'next/link';
import { usePathname } from 'next/navigation';
import { Settings, Users, GitBranch, CalendarClock } from 'lucide-react';
import { cn } from '@/lib/utils';

const navigation = [
    { name: 'General', href: '/settings', icon: Settings, exact: true },
    { name: 'Users & Roles', href: '/settings/users', icon: Users, exact: false },
    { name: 'Process Rules', href: '/settings/process-rules', icon: GitBranch, exact: false },
    { name: 'Scheduling', href: '/settings/scheduling', icon: CalendarClock, exact: false },
];

export default function SettingsLayout({ children }: { children: React.ReactNode }) {
    const pathname = usePathname();

    return (
        <ProtectedRoute>
            <AppShell title="Settings" subtitle="Application preferences and configuration">
                <div className="max-w-7xl mx-auto flex flex-col md:flex-row gap-8">
                    <aside className="w-full md:w-64 flex-shrink-0">
                        <nav className="space-y-1">
                            {navigation.map((item) => {
                                const isActive = item.exact
                                    ? pathname === item.href
                                    : pathname.startsWith(item.href);

                                return (
                                    <Link
                                        key={item.name}
                                        href={item.href}
                                        className={cn(
                                            isActive
                                                ? 'bg-primary/10 text-primary hover:bg-primary/15'
                                                : 'text-muted-foreground hover:bg-muted hover:text-foreground',
                                            'group flex items-center px-3 py-2 text-sm font-medium rounded-md transition-colors'
                                        )}
                                    >
                                        <item.icon
                                            className={cn(
                                                isActive ? 'text-primary' : 'text-muted-foreground group-hover:text-foreground',
                                                'flex-shrink-0 -ml-1 mr-3 h-5 w-5'
                                            )}
                                            aria-hidden="true"
                                        />
                                        <span className="truncate">{item.name}</span>
                                    </Link>
                                );
                            })}
                        </nav>
                    </aside>

                    <main className="flex-1 min-w-0">
                        {children}
                    </main>
                </div>
            </AppShell>
        </ProtectedRoute>
    );
}
