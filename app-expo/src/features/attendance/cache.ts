import AsyncStorage from '@react-native-async-storage/async-storage';

import { ApiError } from '@/api/client';

import { attendanceApi, type AttendanceList } from './api';

/**
 * Last loaded attendance list per training, so a trainer can open a training in a gym without reception that was
 * loaded before. Keyed per user and club like the queue.
 */
const key = (userId: string, clubId: string, trainingId: string) =>
  `clubnesh.attendanceList.v1.${userId}.${clubId}.${trainingId}`;

export type LoadedList = AttendanceList & { fromCache?: boolean };

export async function loadAttendanceList(userId: string | null, clubId: string | null, trainingId: string): Promise<LoadedList> {
  try {
    const list = await attendanceApi.list(trainingId);
    if (userId && clubId) await AsyncStorage.setItem(key(userId, clubId, trainingId), JSON.stringify(list)).catch(() => undefined);
    return list;
  } catch (error) {
    if (error instanceof ApiError && error.isNetworkError && userId && clubId) {
      const cached = await AsyncStorage.getItem(key(userId, clubId, trainingId)).catch(() => null);
      if (cached) return { ...(JSON.parse(cached) as AttendanceList), fromCache: true };
    }
    throw error;
  }
}
