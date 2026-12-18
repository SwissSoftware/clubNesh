import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { useLoad } from '@/lib/useLoad';
import { Button, Card, ErrorBanner, Loading, Row, Screen } from '@/ui';

import { feesApi, type FeePreview } from './api';
import { useAction } from './common';
import { FeePreviewResult, PreviewParamsForm, defaultReferenceDate, type PreviewParams } from './FeePreview';

/** Fee preview (task 7.5): calculates for a Stichtag and groups, stores nothing. */
export function PreviewScreen() {
  const { t } = useTranslation();
  const rules = useLoad(() => feesApi.rules(), []);
  const [params, setParams] = useState<PreviewParams>({ referenceDate: defaultReferenceDate(), groupIds: [] });
  const [preview, setPreview] = useState<FeePreview | null>(null);
  const action = useAction();

  const calculate = async () => {
    const result = await action.run('preview', () => feesApi.preview(params.referenceDate, params.groupIds));
    if (result) setPreview(result);
  };

  if (!rules.data) {
    return <Screen>{rules.loading ? <Loading /> : <ErrorBanner error={rules.error} onRetry={rules.reload} />}</Screen>;
  }
  return (
    <Screen>
      <Card title={t('billing.preview.params')}>
        <PreviewParamsForm groups={rules.data.groups} value={params} onChange={setParams} error={action.error} />
        <ErrorBanner error={action.error} />
        <Row justify="flex-end">
          <Button
            label={t('billing.preview.calculate')}
            onPress={calculate}
            disabled={!params.referenceDate || !params.groupIds.length}
            loading={action.busy === 'preview'}
            testID="preview-calculate"
          />
        </Row>
      </Card>
      {preview ? <FeePreviewResult preview={preview} /> : null}
    </Screen>
  );
}
