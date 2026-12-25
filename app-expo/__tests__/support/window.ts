import { Dimensions } from 'react-native';

/** Changes the window width; wrap in `act` if a component is already rendered. */
export function setWindowWidth(width: number): void {
  const window = Dimensions.get('window');
  Dimensions.set({ window: { ...window, width }, screen: Dimensions.get('screen') });
}

/** Runs each test at the given window width (the Jest preset reports 750 px); restored after each test. */
export function withWindowWidth(width?: number): void {
  let original = Dimensions.get('window').width;
  beforeEach(() => {
    original = Dimensions.get('window').width;
    if (width !== undefined) setWindowWidth(width);
  });
  afterEach(() => setWindowWidth(original));
}
