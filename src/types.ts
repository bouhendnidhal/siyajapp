import {NativeModules} from 'react-native';
import {Language} from './i18n';

export type RiskCategory = 'ADULT' | 'PHISHING' | 'MALWARE' | 'SUSPICIOUS';
export type RiskEvent = {
  id: string;
  domain: string;
  category: RiskCategory;
  action: string;
  timestamp: number;
};
export type CompanionCharacter = 'shield' | 'bear' | 'robot' | 'cat' | 'ghost' | 'custom';
export type CompanionSize = 'small' | 'medium' | 'large';
export type CompanionPosition = 'left' | 'right';
export type CompanionSettings = {
  character: CompanionCharacter;
  size: CompanionSize;
  position: CompanionPosition;
  animations: boolean;
  imagePath: string;
};
export type ProtectionStatus = {
  active: boolean;
  blocked: number;
  warnings: number;
  lastDomain: string;
  lastRisk: string;
  lastFailure: string;
  queries: number;
  forwarded: number;
  upstreamFailures: number;
  dropped: number;
};
export type PermissionStatus = {
  vpn: boolean;
  overlay: boolean;
  notifications: boolean;
  batteryUnrestricted: boolean;
};

export const DEFAULT_SETTINGS: CompanionSettings = {
  character: 'shield',
  size: 'medium',
  position: 'right',
  animations: true,
  imagePath: '',
};

export const engine = NativeModules.DnsProtection as {
  start(): Promise<boolean>;
  stop(): Promise<boolean>;
  status(): Promise<ProtectionStatus>;
  permissions(): Promise<PermissionStatus>;
  previewCompanion(): Promise<boolean>;
  openOverlaySettings(): Promise<boolean>;
  openBatterySettings(): Promise<boolean>;
  openVpnSettings(): Promise<boolean>;
  getRiskHistory(): Promise<string>;
  deleteRiskEvent(id: string): Promise<boolean>;
  clearRiskHistory(): Promise<boolean>;
  getCompanionSettings(): Promise<string>;
  setCompanionSettings(json: string): Promise<string>;
  getCompanionImageDirectory(): Promise<string>;
  getLanguage(): Promise<Language>;
  setLanguage(language: Language): Promise<Language>;
};

export function parseHistory(raw: string | null): RiskEvent[] {
  try {
    const value = JSON.parse(raw ?? '[]');
    if (!Array.isArray(value)) return [];
    return value.filter((item): item is RiskEvent =>
      typeof item?.id === 'string' &&
      typeof item?.domain === 'string' &&
      ['ADULT', 'PHISHING', 'MALWARE', 'SUSPICIOUS'].includes(item?.category) &&
      typeof item?.action === 'string' &&
      typeof item?.timestamp === 'number',
    ).slice(0, 300);
  } catch {
    return [];
  }
}

export function parseSettings(raw: string | null): CompanionSettings {
  try {
    const value = JSON.parse(raw ?? '{}');
    return {
      character: ['shield', 'bear', 'robot', 'cat', 'ghost', 'custom'].includes(value.character)
        ? value.character : 'shield',
      size: ['small', 'medium', 'large'].includes(value.size) ? value.size : 'medium',
      position: value.position === 'left' ? 'left' : 'right',
      animations: value.animations !== false,
      imagePath: typeof value.imagePath === 'string' ? value.imagePath : '',
    };
  } catch {
    return DEFAULT_SETTINGS;
  }
}
