import { api } from '@/api/client';

/** A payment account of the club (spec club-tenancy, "Zahlungskonten"); `qrIban` is computed by the server. */
export type PaymentAccount = {
  id: string;
  label: string;
  iban: string;
  qrIban: boolean;
  holderName: string;
  holderStreet: string | null;
  holderPostalCode: string;
  holderCity: string;
  holderCountry: string | null;
  referencePrefix: string | null;
  isDefault: boolean;
};

export type PaymentAccountInput = Omit<PaymentAccount, 'id' | 'qrIban'>;

export const accountsApi = {
  list: () => api.get<PaymentAccount[]>('/api/club/accounts'),
  create: (input: PaymentAccountInput) => api.post<PaymentAccount>('/api/club/accounts', input),
  update: (id: string, input: PaymentAccountInput) => api.put<PaymentAccount>(`/api/club/accounts/${id}`, input),
  remove: (id: string) => api.delete(`/api/club/accounts/${id}`),
};
