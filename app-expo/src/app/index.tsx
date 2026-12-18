import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

/** Empty start page until login and club selection exist (task 3.8). */
export default function StartPage() {
  const { t } = useTranslation();
  return (
    <View style={styles.container}>
      <Text style={styles.welcome}>{t('start.welcome')}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: 24 },
  welcome: { fontSize: 20 },
});
