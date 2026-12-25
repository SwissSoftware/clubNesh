/**
 * Colours and spacing shared by all screens. The brand colours come from the ClubNesh logo (same family as PayNesh):
 * petrol carries buttons, links and selections; green is the accent for edges, markers and highlights. The bright
 * green is too light for text on white (2.2:1), so text in green uses `success`.
 */
export const colors = {
  primary: '#1C6585',
  primaryText: '#FFFFFF',
  /** Brand green: decorative accents only (borders, markers, switches, spinners). */
  accent: '#2BC48A',
  /** Light green surface, e.g. pressed rows, active tab, success notices. */
  accentSoft: '#E6F6EE',
  danger: '#B3261E',
  success: '#147352',
  warning: '#A15C00',
  text: '#1B2A33',
  muted: '#5A6670',
  border: '#D3DEDB',
  background: '#F3F7F6',
  surface: '#FFFFFF',
  /** Light petrol surface for selected or informational elements. */
  selected: '#E3EEF3',
};

export const spacing = { xs: 4, sm: 8, md: 12, lg: 16, xl: 24 };

/** Content width on large screens (web), so forms and lists stay readable. */
export const maxContentWidth = 960;

/**
 * Below this window width (px) the tab bar shows only icons and the header only the ClubNesh mark;
 * from here on the labels stand beside the icons.
 */
export const compactBreakpoint = 768;

/** Options for every stack navigator: petrol back button and title, tinted page background. */
export const stackScreenOptions = {
  headerTintColor: colors.primary,
  headerTitleStyle: { color: colors.text },
  contentStyle: { backgroundColor: colors.background },
};
