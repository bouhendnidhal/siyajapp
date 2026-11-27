/**
 * @format
 */

import React from 'react';
import ReactTestRenderer from 'react-test-renderer';
import {NativeModules} from 'react-native';
import {tr} from '../src/i18n';

jest.mock('@react-native-async-storage/async-storage', () => ({
  getItem: jest.fn(async (key: string) => key.includes('onboarding') ? 'yes' : null),
  setItem: jest.fn(async () => undefined),
}));
jest.mock('react-native-file-access', () => ({FileSystem: {cp: jest.fn(), unlink: jest.fn()}}));
jest.mock('react-native-image-picker', () => ({launchImageLibrary: jest.fn()}));
NativeModules.DnsProtection = {
  status: async () => ({active: false, blocked: 0, warnings: 0, lastDomain: '', lastRisk: '', lastFailure: ''}),
  permissions: async () => ({vpn: false, overlay: false, notifications: false, batteryUnrestricted: false}),
  getRiskHistory: async () => '[]',
  getCompanionSettings: async () => JSON.stringify({character: 'shield', size: 'medium', position: 'right', animations: true, imagePath: ''}),
  getLanguage: async () => 'ar',
  setLanguage: async (language: string) => language,
};
const App = require('../App').default;
test('renders correctly', async () => {
  await ReactTestRenderer.act(() => {
    ReactTestRenderer.create(<App />);
  });
});

test('has Arabic UI and risk labels', () => {
  expect(tr('ar', 'protectionOff')).toBe('الحماية متوقفة');
  expect(tr('ar', 'phishing')).toBe('تصيّد');
  expect(tr('en', 'protectionOff')).toBe('Protection is off');
});
