import AsyncStorage from '@react-native-async-storage/async-storage';
import {CompanionSettings, RiskEvent} from './types';
import {Language} from './i18n';

export const KEYS = {
  history: '@dnsprotection/risk-history',
  companion: '@dnsprotection/companion',
  onboarding: '@dnsprotection/onboarding',
  language: '@dnsprotection/language',
};

export async function saveHistory(events: RiskEvent[]) {
  await AsyncStorage.setItem(KEYS.history, JSON.stringify(events.slice(0, 300)));
}

export async function saveCompanion(settings: CompanionSettings) {
  await AsyncStorage.setItem(KEYS.companion, JSON.stringify(settings));
}

export async function saveLanguage(language: Language) {
  await AsyncStorage.setItem(KEYS.language, language);
}
