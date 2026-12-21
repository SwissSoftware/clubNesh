import { Platform, type ColorValue } from 'react-native';

import { HeaderBrand, stackScreenOptions } from '@/ui';

import { ClubPageTitle } from './ClubPageTitle';

/**
 * Options for the stack navigators of the tabs (everything under `(app)/` except the start page): the shared
 * `stackScreenOptions`, the ClubNesh logo on the right and, on the web, the club's logo left of the page title.
 * The root stack keeps plain `stackScreenOptions`, so pages without login stay unchanged in the apps.
 *
 * A screen that sets its own `headerRight` (e.g. a save button) replaces the logo and must render `<HeaderBrand />`
 * itself next to its own content.
 *
 * A function, so `Platform.OS` is read when the navigator renders, not when this file loads.
 */
export function tabStackScreenOptions() {
  return {
    ...stackScreenOptions,
    headerRight: () => <HeaderBrand />,
    ...(Platform.OS === 'web'
      ? { headerTitle: (props: { children: string; tintColor?: ColorValue }) => <ClubPageTitle {...props} /> }
      : {}),
  };
}
