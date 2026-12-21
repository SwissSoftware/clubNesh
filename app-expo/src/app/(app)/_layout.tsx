import Ionicons from '@expo/vector-icons/Ionicons';
import { Tabs } from 'expo-router/js-tabs';
import type { ComponentProps } from 'react';
import { Platform } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { AttendanceQueueProvider } from '@/features/attendance/QueueProvider';
import { ClubHeaderTitle } from '@/features/club/ClubHeaderTitle';
import { ClubLogoProvider } from '@/features/club/ClubLogoProvider';
import type { Role } from '@/auth/types';
import { colors, HeaderBrand } from '@/ui';

type IconName = ComponentProps<typeof Ionicons>['name'];

/** Main navigation; each tab is shown only to the roles that may use it (the server checks the rights again). */
export const TABS: { name: string; label: string; icon: IconName; roles: Role[] | 'all' }[] = [
  { name: 'index', label: 'nav.start', icon: 'home-outline', roles: 'all' },
  { name: 'members', label: 'nav.members', icon: 'people-outline', roles: ['ADMIN', 'TREASURER'] },
  { name: 'groups', label: 'nav.groups', icon: 'calendar-outline', roles: ['ADMIN', 'TRAINER'] },
  { name: 'finance', label: 'nav.finance', icon: 'cash-outline', roles: ['ADMIN', 'TREASURER'] },
  { name: 'events', label: 'nav.events', icon: 'flag-outline', roles: ['ADMIN'] },
  { name: 'club', label: 'nav.club', icon: 'settings-outline', roles: 'all' },
];

export default function AppLayout() {
  const { t } = useTranslation();
  const { hasRole, club } = useSession();

  return (
    <AttendanceQueueProvider>
      <ClubLogoProvider>
        <Tabs
          screenOptions={{
            headerShown: false,
            headerStyle: { borderBottomWidth: 3, borderBottomColor: colors.accent },
            tabBarActiveTintColor: colors.primary,
            tabBarInactiveTintColor: colors.muted,
            tabBarActiveBackgroundColor: colors.accentSoft,
            tabBarStyle: { borderTopWidth: 2, borderTopColor: colors.accent },
          }}
        >
          {TABS.map((tab) => (
            <Tabs.Screen
              key={tab.name}
              name={tab.name}
              options={{
                title: t(tab.label),
                href: tab.roles === 'all' || hasRole(...tab.roles) ? undefined : null,
                headerShown: tab.name === 'index',
                headerTitle: tab.name !== 'index' ? undefined : Platform.OS === 'web' ? () => <ClubHeaderTitle /> : club?.name ?? t('appTitle'),
                // Only the start tab shows this header; the other tabs get the logo from `tabStackScreenOptions`.
                headerRight: tab.name === 'index' ? () => <HeaderBrand /> : undefined,
                tabBarIcon: ({ color, size }) => <Ionicons name={tab.icon} color={color as string} size={size} />,
              }}
            />
          ))}
          {/* Attendance of one training, opened from the start page or a group; not a tab of its own. */}
          <Tabs.Screen name="trainings" options={{ href: null }} />
        </Tabs>
      </ClubLogoProvider>
    </AttendanceQueueProvider>
  );
}
