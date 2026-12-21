import Ionicons from '@expo/vector-icons/Ionicons';
import { useRef, useState } from 'react';
import { Modal, Pressable, ScrollView, StyleSheet, Text, View, type ScrollViewInstance } from 'react-native';
import { useTranslation } from 'react-i18next';

import { monthGrid, shiftMonth } from '@/lib/calendar';
import { formatDate, today } from '@/lib/format';

import { Button } from './Button';
import { colors, spacing } from './theme';

type Props = {
  visible: boolean;
  /** ISO date that is marked as selected and decides the month shown on opening; null opens at today's month. */
  value: string | null;
  onSelect: (iso: string) => void;
  onClose: () => void;
};

type MonthView = { year: number; month: number };

const YEARS_BACK = 100;
const YEARS_AHEAD = 10;
const YEAR_COLUMNS = 4;
const YEAR_ROW_HEIGHT = 44;

function monthOf(iso: string): MonthView {
  return { year: Number(iso.slice(0, 4)), month: Number(iso.slice(5, 7)) };
}

/**
 * Month calendar in a modal (same look on web, iOS and Android, no native picker). Weeks start on Monday; tapping the
 * title switches to a year list. Closing without a choice (cancel, backdrop, back button, Esc) only calls `onClose`.
 */
export function DatePickerModal({ visible, value, onSelect, onClose }: Props) {
  const { t } = useTranslation();
  const todayIso = today();
  const [view, setView] = useState<MonthView>(() => monthOf(value ?? todayIso));
  const [choosingYear, setChoosingYear] = useState(false);
  const yearList = useRef<ScrollViewInstance>(null);

  // Every opening starts at the month of the value (or today), in the month view.
  const [wasVisible, setWasVisible] = useState(visible);
  if (visible !== wasVisible) {
    setWasVisible(visible);
    if (visible) {
      setView(monthOf(value ?? todayIso));
      setChoosingYear(false);
    }
  }

  const months = t('common.datePicker.months', { returnObjects: true }) as string[];
  const weekdays = t('common.datePicker.weekdays', { returnObjects: true }) as string[];
  const title = `${months[view.month - 1]} ${view.year}`;
  const grid = monthGrid(view.year, view.month);
  const weeks = Array.from({ length: 6 }, (_, i) => grid.slice(i * 7, i * 7 + 7));
  const firstYear = monthOf(todayIso).year - YEARS_BACK;
  const years = Array.from({ length: YEARS_BACK + YEARS_AHEAD + 1 }, (_, i) => firstYear + i);

  const scrollToViewedYear = () => {
    const row = Math.floor((view.year - firstYear) / YEAR_COLUMNS);
    yearList.current?.scrollTo({ y: Math.max(0, (row - 2) * YEAR_ROW_HEIGHT), animated: false });
  };

  return (
    <Modal transparent visible={visible} animationType="fade" onRequestClose={onClose}>
      <View style={styles.backdrop}>
        <Pressable style={StyleSheet.absoluteFill} onPress={onClose} accessibilityLabel={t('common.close')} />
        <View style={styles.dialog}>
          <View style={styles.header}>
            {choosingYear ? (
              <View style={styles.arrow} />
            ) : (
              <IconButton
                icon="chevron-back"
                label={t('common.datePicker.previousMonth')}
                onPress={() => setView(shiftMonth(view.year, view.month, -1))}
              />
            )}
            <Pressable
              accessibilityRole="button"
              accessibilityHint={t('common.datePicker.chooseYear')}
              onPress={() => setChoosingYear(!choosingYear)}
              style={({ pressed }) => [styles.title, pressed && styles.pressed]}
            >
              <Text style={styles.titleText}>{title}</Text>
              <Ionicons name={choosingYear ? 'caret-up' : 'caret-down'} size={14} color={colors.muted} />
            </Pressable>
            {choosingYear ? (
              <View style={styles.arrow} />
            ) : (
              <IconButton
                icon="chevron-forward"
                label={t('common.datePicker.nextMonth')}
                onPress={() => setView(shiftMonth(view.year, view.month, 1))}
              />
            )}
          </View>

          {choosingYear ? (
            <ScrollView ref={yearList} style={styles.years} contentContainerStyle={styles.yearGrid} onLayout={scrollToViewedYear}>
              {years.map((year) => {
                const selected = year === view.year;
                return (
                  <Pressable
                    key={year}
                    accessibilityRole="button"
                    accessibilityState={{ selected }}
                    onPress={() => {
                      setView({ year, month: view.month });
                      setChoosingYear(false);
                    }}
                    style={({ pressed }) => [styles.year, selected && styles.selected, pressed && styles.pressed]}
                  >
                    <Text style={[styles.dayText, selected && styles.selectedText]}>{year}</Text>
                  </Pressable>
                );
              })}
            </ScrollView>
          ) : (
            <View>
              <View style={styles.week} testID="date-picker-weekdays">
                {weekdays.map((weekday) => (
                  <Text key={weekday} style={[styles.cell, styles.weekday]}>
                    {weekday}
                  </Text>
                ))}
              </View>
              {weeks.map((week) => (
                <View key={week[0].iso} style={styles.week}>
                  {week.map((day) => {
                    const selected = day.iso === value;
                    const isToday = day.iso === todayIso;
                    return (
                      <Pressable
                        key={day.iso}
                        accessibilityRole="button"
                        accessibilityLabel={formatDate(day.iso)}
                        accessibilityState={{ selected }}
                        onPress={() => onSelect(day.iso)}
                        style={({ pressed }) => [
                          styles.cell,
                          styles.day,
                          isToday && styles.today,
                          selected && styles.selected,
                          pressed && styles.pressed,
                        ]}
                      >
                        <Text style={[styles.dayText, !day.inMonth && styles.otherMonth, selected && styles.selectedText]}>
                          {day.day}
                        </Text>
                      </Pressable>
                    );
                  })}
                </View>
              ))}
            </View>
          )}

          <View style={styles.buttons}>
            <Button label={t('common.cancel')} variant="secondary" onPress={onClose} />
          </View>
        </View>
      </View>
    </Modal>
  );
}

function IconButton({ icon, label, onPress }: { icon: 'chevron-back' | 'chevron-forward'; label: string; onPress: () => void }) {
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      onPress={onPress}
      style={({ pressed }) => [styles.arrow, pressed && styles.pressed]}
    >
      <Ionicons name={icon} size={22} color={colors.primary} />
    </Pressable>
  );
}

const styles = StyleSheet.create({
  backdrop: { flex: 1, backgroundColor: 'rgba(0,0,0,0.4)', alignItems: 'center', justifyContent: 'center', padding: spacing.sm },
  dialog: { width: '100%', maxWidth: 360, backgroundColor: colors.surface, borderRadius: 12, padding: spacing.md, gap: spacing.sm },
  header: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  arrow: { width: 44, height: 44, borderRadius: 22, alignItems: 'center', justifyContent: 'center' },
  title: { flexDirection: 'row', alignItems: 'center', gap: spacing.xs, paddingHorizontal: spacing.md, minHeight: 44, borderRadius: 8 },
  titleText: { fontSize: 17, fontWeight: '700', color: colors.text },
  week: { flexDirection: 'row' },
  cell: { flex: 1, minWidth: 40, minHeight: 40, textAlign: 'center' },
  weekday: { fontSize: 13, fontWeight: '600', color: colors.muted, lineHeight: 40 },
  day: { alignItems: 'center', justifyContent: 'center', borderRadius: 20, borderWidth: 2, borderColor: 'transparent' },
  dayText: { fontSize: 15, color: colors.text },
  otherMonth: { color: colors.muted, opacity: 0.6 },
  today: { borderColor: colors.accent },
  selected: { backgroundColor: colors.primary },
  selectedText: { color: colors.primaryText, fontWeight: '700' },
  pressed: { opacity: 0.7 },
  years: { height: 6 * 40 + 40 },
  yearGrid: { flexDirection: 'row', flexWrap: 'wrap' },
  year: { width: `${100 / YEAR_COLUMNS}%`, height: YEAR_ROW_HEIGHT, alignItems: 'center', justifyContent: 'center', borderRadius: 8 },
  buttons: { flexDirection: 'row', justifyContent: 'flex-end' },
});
