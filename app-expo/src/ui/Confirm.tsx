import { createContext, useCallback, useContext, useRef, useState, type ReactNode } from 'react';
import { Modal, StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { Button } from './Button';
import { colors, spacing } from './theme';

type ConfirmOptions = { title?: string; confirmLabel?: string; danger?: boolean };
type Confirm = (message: string, options?: ConfirmOptions) => Promise<boolean>;

const ConfirmContext = createContext<Confirm | null>(null);

/**
 * In-app confirmation dialog. `Alert.alert` does nothing on react-native-web, so all confirmations go through this
 * modal on every platform.
 */
export function ConfirmProvider({ children }: { children: ReactNode }) {
  const { t } = useTranslation();
  const [request, setRequest] = useState<{ message: string; options: ConfirmOptions } | null>(null);
  const resolver = useRef<((value: boolean) => void) | null>(null);

  const confirm = useCallback<Confirm>((message, options = {}) => {
    resolver.current?.(false);
    setRequest({ message, options });
    return new Promise<boolean>((resolve) => {
      resolver.current = resolve;
    });
  }, []);

  const close = (value: boolean) => {
    resolver.current?.(value);
    resolver.current = null;
    setRequest(null);
  };

  return (
    <ConfirmContext.Provider value={confirm}>
      {children}
      <Modal transparent visible={!!request} animationType="fade" onRequestClose={() => close(false)}>
        <View style={styles.backdrop}>
          <View style={styles.dialog} accessibilityRole="alert">
            {request?.options.title ? <Text style={styles.title}>{request.options.title}</Text> : null}
            <Text style={styles.message}>{request?.message}</Text>
            <View style={styles.buttons}>
              <Button label={t('common.cancel')} variant="secondary" onPress={() => close(false)} />
              <Button
                label={request?.options.confirmLabel ?? t('common.confirm')}
                variant={request?.options.danger ? 'danger' : 'primary'}
                onPress={() => close(true)}
                testID="confirm-ok"
              />
            </View>
          </View>
        </View>
      </Modal>
    </ConfirmContext.Provider>
  );
}

export function useConfirm(): Confirm {
  const confirm = useContext(ConfirmContext);
  if (!confirm) throw new Error('useConfirm outside ConfirmProvider');
  return confirm;
}

const styles = StyleSheet.create({
  backdrop: { flex: 1, backgroundColor: 'rgba(0,0,0,0.4)', alignItems: 'center', justifyContent: 'center', padding: spacing.lg },
  dialog: { width: '100%', maxWidth: 420, backgroundColor: colors.surface, borderRadius: 12, padding: spacing.xl, gap: spacing.md },
  title: { fontSize: 18, fontWeight: '700', color: colors.text },
  message: { fontSize: 15, color: colors.text },
  buttons: { flexDirection: 'row', justifyContent: 'flex-end', gap: spacing.sm, flexWrap: 'wrap' },
});
