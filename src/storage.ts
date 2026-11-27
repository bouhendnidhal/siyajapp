import AsyncStorage from '@react-native-async-storage/async-storage';
import {CompanionSettings, RiskEvent} from './types';

export const KEYS = {
  history: '@dnsprotection/risk-history',
  companion: '@dnsprotection/companion',
  onboarding: '@dnsprotection/onboarding',
};

export async function saveHistory(events: RiskEvent[]) {
  await AsyncStorage.setItem(KEYS.history, JSON.stringify(events.slice(0, 300)));
}

export async function saveCompanion(settings: CompanionSettings) {
  await AsyncStorage.setItem(KEYS.companion, JSON.stringify(settings));
}
