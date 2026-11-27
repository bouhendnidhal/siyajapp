import React, {createContext, useCallback, useContext, useEffect, useRef, useState} from 'react';
import {
  Alert, AppState, FlatList, Image, Linking, PermissionsAndroid, Platform, Pressable,
  ScrollView, StatusBar, StyleSheet, Switch, Text as NativeText, useColorScheme, View,
} from 'react-native';
import AsyncStorage from '@react-native-async-storage/async-storage';
import {FileSystem} from 'react-native-file-access';
import {launchImageLibrary} from 'react-native-image-picker';
import {SafeAreaProvider, useSafeAreaInsets} from 'react-native-safe-area-context';
import {KEYS, saveCompanion, saveHistory, saveLanguage} from './src/storage';
import {Language, tr} from './src/i18n';
import {theme, Theme} from './src/theme';
import {
  CompanionCharacter, CompanionPosition, CompanionSettings, CompanionSize,
  DEFAULT_SETTINGS, engine, parseHistory, parseSettings, PermissionStatus,
  ProtectionStatus, RiskCategory, RiskEvent,
} from './src/types';

type Tab = 'home' | 'history' | 'settings';
type Filter = 'ALL' | 'ADULT' | 'DANGEROUS' | 'SUSPICIOUS';
const CHARACTERS: {id: CompanionCharacter; face: string}[] = [
  {id: 'shield', face: '🛡️'},
  {id: 'bear', face: '🐻'},
  {id: 'robot', face: '🤖'},
  {id: 'cat', face: '🐱'},
  {id: 'ghost', face: '👻'},
];

const LanguageContext = createContext<Language>('en');
function Text({style, ...props}: React.ComponentProps<typeof NativeText>) {
  const language = useContext(LanguageContext);
  return <NativeText {...props} style={[
    language === 'ar' && styles.arabicText,
    style,
  ]} />;
}

export default function App() {
  const dark = useColorScheme() === 'dark';
  const colors = theme(dark);
  return <SafeAreaProvider>
    <StatusBar barStyle={dark ? 'light-content' : 'dark-content'} />
    <ProtectionApp colors={colors} />
  </SafeAreaProvider>;
}

function ProtectionApp({colors}: {colors: Theme}) {
  const insets = useSafeAreaInsets();
  const [tab, setTab] = useState<Tab>('home');
  const [filter, setFilter] = useState<Filter>('ALL');
  const [status, setStatus] = useState<ProtectionStatus | null>(null);
  const [permissions, setPermissions] = useState<PermissionStatus | null>(null);
  const [history, setHistory] = useState<RiskEvent[]>([]);
  const [companion, setCompanion] = useState<CompanionSettings>(DEFAULT_SETTINGS);
  const [showIntro, setShowIntro] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [language, setLanguage] = useState<Language>('en');
  const t = (key: Parameters<typeof tr>[1]) => tr(language, key);
  const historyRef = useRef('');

  const refreshStatus = useCallback(async () => {
    try {
      const [nextStatus, nextPermissions] = await Promise.all([engine.status(), engine.permissions()]);
      setStatus(nextStatus);
      setPermissions(nextPermissions);
    } catch (failure) {setError(String(failure));}
  }, []);

  const refreshHistory = useCallback(async () => {
    try {
      const raw = await engine.getRiskHistory();
      if (raw !== historyRef.current) {
        const events = parseHistory(raw);
        historyRef.current = raw;
        setHistory(events);
        await saveHistory(events);
      }
    } catch (failure) {setError(String(failure));}
  }, []);

  const refreshCompanion = useCallback(async () => {
    try {
      const settings = parseSettings(await engine.getCompanionSettings());
      setCompanion(settings);
      await saveCompanion(settings);
    } catch (failure) {setError(String(failure));}
  }, []);

  useEffect(() => {
    let live = true;
    let statusTimer: ReturnType<typeof setInterval> | undefined;
    let historyTimer: ReturnType<typeof setInterval> | undefined;
    function stopPolling() {
      if (statusTimer) clearInterval(statusTimer);
      if (historyTimer) clearInterval(historyTimer);
      statusTimer = undefined;
      historyTimer = undefined;
    }
    function startPolling() {
      if (statusTimer) return;
      statusTimer = setInterval(refreshStatus, 2500);
      historyTimer = setInterval(refreshHistory, 4000);
    }
    async function load() {
      try {
        const [cachedHistory, cachedCompanion, intro, oldIntro, cachedLanguage] = await Promise.all([
          AsyncStorage.getItem(KEYS.history),
          AsyncStorage.getItem(KEYS.companion),
          AsyncStorage.getItem(KEYS.onboarding),
          AsyncStorage.getItem('setup-intro-seen'),
          AsyncStorage.getItem(KEYS.language),
        ]);
        if (!live) return;
        const events = parseHistory(cachedHistory);
        historyRef.current = cachedHistory ?? '';
        setHistory(events);
        setCompanion(parseSettings(cachedCompanion));
        setShowIntro(intro !== 'yes' && oldIntro !== 'yes');
        const savedLanguage = await engine.getLanguage().catch(() => cachedLanguage);
        if (live) setLanguage(savedLanguage === 'ar' ? 'ar' : 'en');
        await Promise.all([refreshStatus(), refreshHistory(), refreshCompanion()]);
      } catch (failure) {if (live) setError(String(failure));}
    }
    load();
    if (AppState.currentState === 'active') startPolling();
    const subscription = AppState.addEventListener('change', state => {
      if (state === 'active') {
        refreshStatus();
        refreshHistory();
        refreshCompanion();
        startPolling();
      } else {
        stopPolling();
      }
    });
    return () => {
      live = false;
      stopPolling();
      subscription.remove();
    };
  }, [refreshStatus, refreshHistory, refreshCompanion]);

  async function toggleProtection() {
    setBusy(true); setError('');
    try {
      if (status?.active) await engine.stop();
      else await engine.start();
      setTimeout(refreshStatus, 700);
    } catch (failure) {setError(String(failure));}
    finally {setBusy(false);}
  }

  async function updateCompanion(next: CompanionSettings): Promise<boolean> {
    try {
      const normalized = parseSettings(await engine.setCompanionSettings(JSON.stringify(next)));
      setCompanion(normalized);
      saveCompanion(normalized).catch(failure => setError(String(failure)));
      return true;
    } catch (failure) {setError(String(failure)); return false;}
  }

  async function importPhoto() {
    try {
      const result = await launchImageLibrary({
        mediaType: 'photo', selectionLimit: 1, maxWidth: 512, maxHeight: 512, quality: 0.9,
      });
      if (result.didCancel) return;
      if (result.errorCode) throw new Error(result.errorMessage || result.errorCode);
      const source = result.assets?.[0]?.uri;
      if (!source) throw new Error(t('noImage'));
      const directory = await engine.getCompanionImageDirectory();
      const destination = directory + '/companion-' + Date.now() + '.jpg';
      await FileSystem.cp(source, destination);
      const previous = companion.imagePath;
      const saved = await updateCompanion({...companion, character: 'custom', imagePath: destination});
      if (!saved) {
        await FileSystem.unlink(destination).catch(() => undefined);
      } else if (previous && previous !== destination) {
        FileSystem.unlink(previous).catch(() => undefined);
      }
    } catch (failure) {setError(String(failure));}
  }

  async function deleteEvent(id: string) {
    try {
      await engine.deleteRiskEvent(id);
      await refreshHistory();
    } catch (failure) {setError(String(failure));}
  }

  function clearHistory() {
    Alert.alert(t('clearQuestion'), t('clearDetail'), [
      {text: t('cancel'), style: 'cancel'},
      {text: t('clear'), style: 'destructive', onPress: async () => {
        try {await engine.clearRiskHistory(); await refreshHistory();}
        catch (failure) {setError(String(failure));}
      }},
    ]);
  }

  function resetCompanion() {
    Alert.alert(t('restoreQuestion'), t('restoreDetail'), [
      {text: t('cancel'), style: 'cancel'},
      {text: t('restore'), onPress: () => updateCompanion(DEFAULT_SETTINGS)},
    ]);
  }

  async function requestNotifications() {
    if (Platform.OS === 'android' && Platform.Version >= 33) {
      await PermissionsAndroid.request(PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS);
      refreshStatus();
    }
  }

  async function changeLanguage(next: Language) {
    try {
      await engine.setLanguage(next);
      setLanguage(next);
      await saveLanguage(next);
    } catch (failure) {setError(String(failure));}
  }

  function openDeveloperLink(url: string) {
    Linking.openURL(url).catch(failure => setError(String(failure)));
  }

  const filtered = history.filter(item => {
    if (filter === 'ALL') return true;
    if (filter === 'DANGEROUS') return item.category === 'PHISHING' || item.category === 'MALWARE';
    return item.category === filter;
  });
  const blockedCount = history.filter(item => item.category !== 'SUSPICIOUS').length;
  const warningCount = history.filter(item => item.category === 'SUSPICIOUS').length;

  return <LanguageContext.Provider value={language}>
    <View style={[styles.root, {backgroundColor: colors.background}, language === 'ar' ? styles.rtl : styles.ltr]}>
    {tab === 'home' && <ScrollView
      contentContainerStyle={[styles.scroll, {paddingTop: insets.top + 22}]}
      showsVerticalScrollIndicator={false}>
      <Header title={t('appName')} subtitle={t('homeSubtitle')} colors={colors} />
      {showIntro && <View style={[styles.intro, {backgroundColor: colors.greenTint}]}>
        <Text style={[styles.introTitle, {color: colors.text}]}>{t('introTitle')}</Text>
        <Text style={[styles.body, {color: colors.muted}]}>
          {t('introBody')}
        </Text>
        <Pressable onPress={async () => {
          await AsyncStorage.setItem(KEYS.onboarding, 'yes');
          setShowIntro(false);
        }} accessibilityRole="button"><Text style={[styles.inlineAction, {color: colors.green}]}>{t('continue')}</Text></Pressable>
      </View>}
      <View style={[styles.hero, {backgroundColor: colors.surface, borderColor: colors.line}]}>
        <View style={styles.heroTop}>
          <Text style={styles.heroEmoji}>{status?.active ? '🛡️' : '◌'}</Text>
          <View style={styles.heroText}>
            <Text style={[styles.heroTitle, {color: colors.text}]}>
              {status?.active ? t('protectionOn') : t('protectionOff')}
            </Text>
            <Text style={[styles.body, {color: colors.muted}]}>
              {status?.active ? t('running') : t('turnOnHint')}
            </Text>
          </View>
        </View>
        <Pressable
          accessibilityRole="button"
          disabled={busy}
          onPress={toggleProtection}
          style={[styles.primaryButton, {backgroundColor: status?.active ? colors.elevated : colors.green}]}>
          <Text style={[styles.primaryButtonText, {color: status?.active ? colors.text : colors.onGreen}]}>
            {busy ? t('pleaseWait') : status?.active ? t('turnOff') : t('turnOn')}
          </Text>
        </Pressable>
      </View>
      <View style={styles.metrics}>
        <Metric label={t('blocked')} value={blockedCount} color={colors.red} colors={colors} />
        <Metric label={t('warnings')} value={warningCount} color={colors.amber} colors={colors} />
      </View>
      <View style={styles.sectionHeader}>
        <Text style={[styles.sectionTitle, {color: colors.text}]}>{t('companion')}</Text>
        <Pressable onPress={() => setTab('settings')} accessibilityRole="button">
          <Text style={[styles.inlineAction, {color: colors.green}]}>{t('customize')}</Text>
        </Pressable>
      </View>
      <View style={[styles.companionRow, {borderColor: colors.line}]}>
        <Avatar settings={companion} size={58} colors={colors} />
        <View style={styles.fill}>
          <Text style={[styles.rowTitle, {color: colors.text}]}>
            {companion.character === 'custom' ? t('yourImage') : t(companion.character)}
          </Text>
          <Text style={[styles.caption, {color: colors.muted}]}>
            {t(companion.size)} · {t(companion.position)} {t('edge')}
          </Text>
        </View>
        {status?.active && permissions?.overlay && <Pressable
          onPress={() => engine.previewCompanion().catch(failure => setError(String(failure)))}
          accessibilityRole="button">
          <Text style={[styles.inlineAction, {color: colors.green}]}>{t('preview')}</Text>
        </Pressable>}
      </View>
      <View style={styles.sectionHeader}>
        <Text style={[styles.sectionTitle, {color: colors.text}]}>{t('recentRisk')}</Text>
        <Pressable onPress={() => setTab('history')} accessibilityRole="button">
          <Text style={[styles.inlineAction, {color: colors.green}]}>{t('seeHistory')}</Text>
        </Pressable>
      </View>
      {history[0] ? <EventRow item={history[0]} colors={colors} compact /> :
        <Text style={[styles.body, {color: colors.muted}]}>{t('noRiskDomains')}</Text>}
      {permissions && (!permissions.overlay || !permissions.notifications) &&
        <View style={[styles.notice, {backgroundColor: colors.surface, borderColor: colors.line}]}>
          <Text style={[styles.rowTitle, {color: colors.text}]}>{t('finishSetup')}</Text>
          <Text style={[styles.body, {color: colors.muted}]}>
            {permissions.overlay ? t('allowNotifications') : t('allowOverlay')}
          </Text>
          <Pressable onPress={() => setTab('settings')} accessibilityRole="button">
            <Text style={[styles.inlineAction, {color: colors.green}]}>{t('openPermissions')}</Text>
          </Pressable>
        </View>}
      {!!status?.lastFailure && <Text style={[styles.error, {color: colors.red}]}>{status.lastFailure}</Text>}
    </ScrollView>}

    {tab === 'history' && <FlatList
      data={filtered}
      keyExtractor={item => item.id}
      contentContainerStyle={[styles.scroll, {paddingTop: insets.top + 22}]}
      ListHeaderComponent={<>
        <Header title={t('historyTitle')} subtitle={t('historySubtitle')} colors={colors} />
        <Text style={[styles.body, {color: colors.muted}]}>
          {t('historyPrivacy')}
        </Text>
        <View style={styles.filterRow}>
          {(['ALL', 'ADULT', 'DANGEROUS', 'SUSPICIOUS'] as Filter[]).map(value =>
            <Chip key={value} selected={filter === value} label={t(value === 'ALL' ? 'all' : value === 'ADULT' ? 'adult' : value === 'DANGEROUS' ? 'dangerous' : 'suspicious')}
              colors={colors} onPress={() => setFilter(value)} />)}
        </View>
        {history.length > 0 && <Pressable onPress={clearHistory} accessibilityRole="button">
          <Text style={[styles.inlineAction, {color: colors.red}]}>{t('clearAll')}</Text>
        </Pressable>}
      </>}
      ListEmptyComponent={<Text style={[styles.empty, {color: colors.muted}]}>
        {history.length ? t('noCategoryEvents') : t('noEvents')}
      </Text>}
      renderItem={({item}) => <EventRow item={item} colors={colors}
        onDelete={() => deleteEvent(item.id)} />}
      showsVerticalScrollIndicator={false}
    />}

    {tab === 'settings' && <ScrollView
      contentContainerStyle={[styles.scroll, {paddingTop: insets.top + 22}]}
      showsVerticalScrollIndicator={false}>
      <View style={[styles.creditBar, {backgroundColor: colors.surface, borderColor: colors.line}]}>
        <Text style={[styles.creditText, {color: colors.muted}]}>{t('madeBy')}</Text>
        <View style={styles.socialLinks}>
          <Pressable onPress={() => openDeveloperLink('https://github.com/bouhendnidhal')}
            accessibilityRole="link" accessibilityLabel="Nidhal Bouhend on GitHub"
            hitSlop={8} style={[styles.socialIcon, {backgroundColor: colors.elevated}]}>
            <Text style={[styles.socialIconText, {color: colors.text}]}>GH</Text>
          </Pressable>
          <Pressable onPress={() => openDeveloperLink('https://www.linkedin.com/in/bouhendnidhal/')}
            accessibilityRole="link" accessibilityLabel="Nidhal Bouhend on LinkedIn"
            hitSlop={8} style={[styles.socialIcon, styles.linkedinIcon]}>
            <Text style={styles.linkedinIconText}>in</Text>
          </Pressable>
        </View>
      </View>
      <Header title={t('settings')} subtitle={t('settingsSubtitle')} colors={colors} />
      <Text style={[styles.sectionTitle, {color: colors.text}]}>{t('companion')}</Text>
      <Text style={[styles.body, {color: colors.muted}]}>
        {t('companionDetail')}
      </Text>
      <View style={[styles.previewCard, {backgroundColor: colors.surface, borderColor: colors.line}]}>
        <Avatar settings={companion} size={80} colors={colors} />
        <View style={styles.fill}>
          <Text style={[styles.rowTitle, {color: colors.text}]}>{t('previewWarning')}</Text>
          <Text style={[styles.caption, {color: colors.muted}]}>
            {t('previewDetail')}
          </Text>
        </View>
      </View>
      {status?.active && permissions?.overlay && <Pressable
        onPress={() => engine.previewCompanion().catch(failure => setError(String(failure)))}
        style={styles.previewLink} accessibilityRole="button">
        <Text style={[styles.inlineAction, {color: colors.green}]}>{t('showPreview')}</Text>
      </Pressable>}
      <Text style={[styles.groupLabel, {color: colors.muted}]}>{t('character')}</Text>
      <View style={styles.characterGrid}>
        {CHARACTERS.map(option =>
          <Pressable key={option.id} accessibilityRole="button"
            onPress={() => updateCompanion({...companion, character: option.id})}
            style={[styles.character, {
              backgroundColor: colors.surface,
              borderColor: companion.character === option.id ? colors.green : colors.line,
            }]}>
            <Text style={styles.characterEmoji}>{option.face}</Text>
            <Text style={[styles.characterLabel, {color: colors.text}]}>{t(option.id === 'custom' ? 'yourImage' : option.id)}</Text>
          </Pressable>)}
      </View>
      <Pressable onPress={importPhoto} style={[styles.outlineButton, {borderColor: colors.line}]}
        accessibilityRole="button">
        <Text style={[styles.outlineText, {color: colors.text}]}>{t('chooseImage')}</Text>
      </Pressable>
      <Text style={[styles.groupLabel, {color: colors.muted}]}>{t('size')}</Text>
      <View style={styles.choiceRow}>
        {(['small', 'medium', 'large'] as CompanionSize[]).map(value =>
          <Choice key={value} label={t(value)} selected={companion.size === value}
            colors={colors} onPress={() => updateCompanion({...companion, size: value})} />)}
      </View>
      <Text style={[styles.groupLabel, {color: colors.muted}]}>{t('defaultEdge')}</Text>
      <View style={styles.choiceRow}>
        {(['left', 'right'] as CompanionPosition[]).map(value =>
          <Choice key={value} label={t(value)} selected={companion.position === value}
            colors={colors} onPress={() => updateCompanion({...companion, position: value})} />)}
      </View>
      <View style={[styles.switchRow, {borderColor: colors.line}]}>
        <View style={styles.fill}>
          <Text style={[styles.rowTitle, {color: colors.text}]}>{t('lightAnimations')}</Text>
          <Text style={[styles.caption, {color: colors.muted}]}>{t('animationDetail')}</Text>
        </View>
        <Switch value={companion.animations}
          onValueChange={value => {updateCompanion({...companion, animations: value});}}
          trackColor={{false: colors.line, true: colors.green}} accessibilityLabel={t('animationLabel')} />
      </View>
      <Pressable onPress={resetCompanion} accessibilityRole="button">
        <Text style={[styles.inlineAction, styles.reset, {color: colors.red}]}>{t('restoreAppearance')}</Text>
      </Pressable>
      <Text style={[styles.sectionTitle, styles.sectionGap, {color: colors.text}]}>{t('language')}</Text>
      <Text style={[styles.body, {color: colors.muted}]}>{t('languageDetail')}</Text>
      <View style={styles.choiceRow}>
        <Choice label={t('english')} selected={language === 'en'} colors={colors} onPress={() => changeLanguage('en')} />
        <Choice label={t('arabic')} selected={language === 'ar'} colors={colors} onPress={() => changeLanguage('ar')} />
      </View>
      <Text style={[styles.sectionTitle, styles.sectionGap, {color: colors.text}]}>{t('permissions')}</Text>
      <PermissionRow title="VPN" ready={permissions?.vpn} detail={t('vpnDetail')}
        colors={colors} action={t('startProtection')} onPress={toggleProtection} />
      <PermissionRow title={t('overlay')} ready={permissions?.overlay}
        detail={t('overlayDetail')} colors={colors}
        action={t('openSettings')} onPress={() => engine.openOverlaySettings().catch(failure => setError(String(failure)))} />
      <PermissionRow title={t('notifications')} ready={permissions?.notifications}
        detail={t('notificationDetail')} colors={colors}
        action={t('allow')} onPress={requestNotifications} />
      <PermissionRow title={t('battery')} ready={permissions?.batteryUnrestricted}
        detail={t('batteryDetail')} colors={colors}
        action={t('openSettings')} onPress={() => engine.openBatterySettings().catch(failure => setError(String(failure)))} />
      <Pressable onPress={() => engine.openVpnSettings().catch(failure => setError(String(failure)))}
        accessibilityRole="button" style={styles.settingsLink}>
        <Text style={[styles.inlineAction, {color: colors.green}]}>{t('vpnSettings')}</Text>
      </Pressable>
      <Text style={[styles.sectionTitle, styles.sectionGap, {color: colors.text}]}>{t('privacyTitle')}</Text>
      <Text style={[styles.body, {color: colors.muted}]}>
        {t('blocklistDetail')}
      </Text>
      <Text style={[styles.body, styles.privacy, {color: colors.muted}]}>
        {t('privacyDetail')}
      </Text>
    </ScrollView>}

    {!!error && <Pressable onPress={() => setError('')}
      style={[styles.errorBar, {backgroundColor: colors.red}]} accessibilityRole="button">
      <Text style={styles.errorBarText}>{error} · {t('dismiss')}</Text>
    </Pressable>}
    <View style={[styles.tabBar, {
      backgroundColor: colors.surface, borderColor: colors.line, paddingBottom: Math.max(insets.bottom, 10),
    }]}>
      {(['home', 'history', 'settings'] as Tab[]).map(value =>
        <Pressable key={value} onPress={() => setTab(value)} accessibilityRole="tab"
          accessibilityState={{selected: tab === value}} style={styles.tab}>
          <Text style={[styles.tabLabel, {color: tab === value ? colors.green : colors.muted}]}>
            {t(value)}
          </Text>
          {tab === value && <View style={[styles.tabMark, {backgroundColor: colors.green}]} />}
        </Pressable>)}
    </View>
  </View></LanguageContext.Provider>;
}

function Header({title, subtitle, colors}: {title: string; subtitle: string; colors: Theme}) {
  return <View style={styles.header}>
    <Text style={[styles.eyebrow, {color: colors.green}]}>{subtitle}</Text>
    <Text style={[styles.title, {color: colors.text}]}>{title}</Text>
  </View>;
}

function Avatar({settings, size, colors}: {settings: CompanionSettings; size: number; colors: Theme}) {
  const face = CHARACTERS.find(item => item.id === settings.character)?.face ?? '🛡️';
  return <View style={[styles.avatar, {width: size, height: size, backgroundColor: colors.greenTint}]}>
    {settings.character === 'custom' && settings.imagePath ?
      <Image source={{uri: 'file://' + settings.imagePath}}
        style={{width: size, height: size, borderRadius: size / 2}} /> :
      <Text style={{fontSize: size * 0.52}}>{face}</Text>}
  </View>;
}

function Metric({label, value, color, colors}: {
  label: string; value: number; color: string; colors: Theme;
}) {
  return <View style={[styles.metric, {backgroundColor: colors.surface, borderColor: colors.line}]}>
    <Text style={[styles.metricNumber, {color}]}>{value}</Text>
    <Text style={[styles.caption, {color: colors.muted}]}>{label}</Text>
  </View>;
}

function EventRow({item, colors, compact, onDelete}: {
  item: RiskEvent; colors: Theme; compact?: boolean; onDelete?: () => void;
}) {
  const tint = riskColor(item.category, colors);
  const language = useContext(LanguageContext);
  const date = new Date(item.timestamp).toLocaleString(language === 'ar' ? 'ar-DZ' : 'en-US');
  return <View style={[styles.eventRow, {borderColor: colors.line}]}>
    <View style={styles.fill}>
      <Text style={[styles.eventCategory, {color: tint}]}>{riskLabel(item.category, language)}</Text>
      <Text style={[styles.rowTitle, {color: colors.text}, styles.domain]} numberOfLines={2}>{item.domain}</Text>
      <Text style={[styles.caption, {color: colors.muted}]}>
        {actionLabel(item.action, language)} · {date}
      </Text>
    </View>
    {!compact && onDelete && <Pressable onPress={onDelete} accessibilityRole="button"
      accessibilityLabel={tr(language, 'delete') + ' ' + item.domain} style={styles.deleteButton}>
      <Text style={[styles.deleteText, {color: colors.muted}]}>×</Text>
    </Pressable>}
  </View>;
}

function Chip({label, selected, colors, onPress}: {
  label: string; selected: boolean; colors: Theme; onPress: () => void;
}) {
  return <Pressable onPress={onPress} accessibilityRole="button"
    style={[styles.chip, {
      backgroundColor: selected ? colors.greenTint : colors.surface,
      borderColor: selected ? colors.green : colors.line,
    }]}>
    <Text style={[styles.chipText, {color: selected ? colors.green : colors.muted}]}>{label}</Text>
  </Pressable>;
}

function Choice({label, selected, colors, onPress}: {
  label: string; selected: boolean; colors: Theme; onPress: () => void;
}) {
  return <Pressable onPress={onPress} accessibilityRole="button"
    style={[styles.choice, {
      backgroundColor: selected ? colors.greenTint : colors.surface,
      borderColor: selected ? colors.green : colors.line,
    }]}>
    <Text style={[styles.choiceText, {color: selected ? colors.green : colors.text}]}>{label}</Text>
  </Pressable>;
}

function PermissionRow({title, ready, detail, action, colors, onPress}: {
  title: string; ready?: boolean; detail: string; action: string; colors: Theme; onPress: () => void;
}) {
  const language = useContext(LanguageContext);
  return <View style={[styles.permissionRow, {borderColor: colors.line}]}>
    <View style={styles.fill}>
      <Text style={[styles.rowTitle, {color: colors.text}]}>{title}</Text>
      <Text style={[styles.caption, {color: colors.muted}]}>{detail}</Text>
    </View>
    {ready ? <Text style={[styles.ready, {color: colors.green}]}>{tr(language, 'ready')}</Text> :
      <Pressable onPress={onPress} accessibilityRole="button">
        <Text style={[styles.inlineAction, {color: colors.green}]}>{action}</Text>
      </Pressable>}
  </View>;
}

function riskLabel(value: RiskCategory, language: Language) {
  return tr(language, value === 'ADULT' ? 'adultContent' :
    value === 'SUSPICIOUS' ? 'suspicious' :
    value === 'PHISHING' ? 'phishing' : 'malware');
}
function riskColor(value: RiskCategory, colors: Theme) {
  return value === 'ADULT' ? colors.red : value === 'SUSPICIOUS' ? colors.amber : colors.red;
}
function actionLabel(value: string, language: Language) {
  if (value === 'blocked') return tr(language, 'blocked');
  if (value === 'warned') return tr(language, 'warned');
  if (value === 'left_site') return tr(language, 'leftWebsite');
  if (value.startsWith('allowed_')) return tr(language, 'temporarilyAllowed');
  return value.replace(/_/g, ' ');
}

const styles = StyleSheet.create({
  root: {flex: 1},
  rtl: {direction: 'rtl'},
  ltr: {direction: 'ltr'},
  arabicText: {fontFamily: 'IBMPlexSansArabic', textAlign: 'right', writingDirection: 'rtl'},
  domain: {writingDirection: 'ltr', textAlign: 'left'},
  scroll: {paddingHorizontal: 22, paddingBottom: 32},
  creditBar: {height: 32, borderWidth: 1, borderRadius: 10, borderCurve: 'continuous',
    paddingHorizontal: 10, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between',
    marginBottom: 16},
  creditText: {fontSize: 11, fontWeight: '600'},
  socialLinks: {flexDirection: 'row', alignItems: 'center', gap: 7},
  socialIcon: {width: 20, height: 20, borderRadius: 6, borderCurve: 'continuous',
    alignItems: 'center', justifyContent: 'center'},
  socialIconText: {fontFamily: 'sans-serif', fontSize: 8, fontWeight: '800',
    textAlign: 'center', writingDirection: 'ltr'},
  linkedinIcon: {backgroundColor: '#0A66C2'},
  linkedinIconText: {color: '#FFFFFF', fontFamily: 'sans-serif', fontSize: 11,
    fontWeight: '800', textAlign: 'center', writingDirection: 'ltr'},
  header: {marginBottom: 24},
  eyebrow: {fontSize: 11, fontWeight: '800', letterSpacing: 1.7},
  title: {fontSize: 32, fontWeight: '700', letterSpacing: -0.9, marginTop: 5},
  intro: {borderRadius: 14, padding: 18, marginBottom: 20, gap: 10},
  introTitle: {fontSize: 17, fontWeight: '700'},
  body: {fontSize: 14, lineHeight: 21},
  hero: {borderRadius: 18, borderWidth: 1, padding: 18},
  heroTop: {flexDirection: 'row', alignItems: 'center', gap: 14, marginBottom: 18},
  heroEmoji: {fontSize: 34, width: 46, textAlign: 'center'},
  heroText: {flex: 1},
  heroTitle: {fontSize: 20, fontWeight: '700', marginBottom: 4},
  primaryButton: {height: 46, borderRadius: 11, justifyContent: 'center', alignItems: 'center'},
  primaryButtonText: {fontSize: 15, fontWeight: '700'},
  metrics: {flexDirection: 'row', gap: 12, marginTop: 14},
  metric: {flex: 1, borderRadius: 14, borderWidth: 1, paddingVertical: 16, paddingHorizontal: 17},
  metricNumber: {fontSize: 29, fontWeight: '700'},
  caption: {fontSize: 12, lineHeight: 17, marginTop: 3},
  sectionHeader: {flexDirection: 'row', alignItems: 'baseline', justifyContent: 'space-between', marginTop: 28, marginBottom: 12},
  sectionTitle: {fontSize: 19, fontWeight: '700'},
  inlineAction: {fontSize: 13, fontWeight: '700'},
  companionRow: {flexDirection: 'row', alignItems: 'center', gap: 13, paddingVertical: 14, borderTopWidth: 1, borderBottomWidth: 1},
  fill: {flex: 1},
  rowTitle: {fontSize: 15, fontWeight: '600'},
  avatar: {borderRadius: 999, alignItems: 'center', justifyContent: 'center', overflow: 'hidden'},
  eventRow: {flexDirection: 'row', alignItems: 'center', borderBottomWidth: 1, paddingVertical: 14},
  eventCategory: {fontSize: 10, fontWeight: '800', letterSpacing: 1.2, marginBottom: 4},
  deleteButton: {paddingHorizontal: 8, paddingVertical: 4},
  deleteText: {fontSize: 27, lineHeight: 29},
  notice: {borderRadius: 13, borderWidth: 1, padding: 16, marginTop: 24, gap: 8},
  error: {fontSize: 12, marginTop: 18},
  filterRow: {flexDirection: 'row', flexWrap: 'wrap', gap: 7, marginTop: 20, marginBottom: 16},
  chip: {borderWidth: 1, borderRadius: 20, paddingHorizontal: 12, paddingVertical: 8},
  chipText: {fontSize: 12, fontWeight: '700'},
  empty: {fontSize: 14, marginTop: 45, textAlign: 'center'},
  previewCard: {flexDirection: 'row', gap: 16, borderWidth: 1, borderRadius: 15, alignItems: 'center', padding: 16, marginTop: 15},
  previewLink: {marginTop: 12},
  groupLabel: {fontSize: 11, fontWeight: '800', letterSpacing: 1.2, marginTop: 27, marginBottom: 11},
  characterGrid: {flexDirection: 'row', flexWrap: 'wrap', gap: 9},
  character: {width: '30%', borderWidth: 1, borderRadius: 13, alignItems: 'center', paddingVertical: 13},
  characterEmoji: {fontSize: 30},
  characterLabel: {fontSize: 12, fontWeight: '600', marginTop: 4},
  outlineButton: {borderWidth: 1, borderRadius: 11, height: 43, alignItems: 'center', justifyContent: 'center', marginTop: 12},
  outlineText: {fontSize: 14, fontWeight: '600'},
  choiceRow: {flexDirection: 'row', gap: 8},
  choice: {flex: 1, borderWidth: 1, borderRadius: 11, height: 43, alignItems: 'center', justifyContent: 'center'},
  choiceText: {fontSize: 13, fontWeight: '700'},
  switchRow: {flexDirection: 'row', alignItems: 'center', borderBottomWidth: 1, paddingVertical: 15, marginTop: 18},
  reset: {marginTop: 18},
  sectionGap: {marginTop: 34, marginBottom: 10},
  permissionRow: {flexDirection: 'row', alignItems: 'center', gap: 10, paddingVertical: 14, borderBottomWidth: 1},
  ready: {fontSize: 12, fontWeight: '700'},
  settingsLink: {marginTop: 16},
  privacy: {marginTop: 10},
  errorBar: {paddingHorizontal: 17, paddingVertical: 9},
  errorBarText: {color: '#FFFFFF', fontSize: 12},
  tabBar: {flexDirection: 'row', borderTopWidth: 1, paddingTop: 7},
  tab: {flex: 1, alignItems: 'center', paddingVertical: 7},
  tabLabel: {fontSize: 13, fontWeight: '700'},
  tabMark: {width: 24, height: 3, borderRadius: 2, marginTop: 5},
});

