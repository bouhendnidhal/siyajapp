export type Theme = {
  background: string;
  surface: string;
  elevated: string;
  line: string;
  text: string;
  muted: string;
  green: string;
  onGreen: string;
  greenTint: string;
  amber: string;
  red: string;
  blue: string;
};

export function theme(dark: boolean): Theme {
  return dark ? {
    background: '#111A1D',
    surface: '#1B282B',
    elevated: '#253438',
    line: '#34464A',
    text: '#F1F5F2',
    muted: '#A9BAB4',
    green: '#71D3A3',
    onGreen: '#FFFFFF',
    greenTint: '#213C35',
    amber: '#F2C06B',
    red: '#F08188',
    blue: '#94B9FA',
  } : {
    background: '#F5F7F3',
    surface: '#FFFFFF',
    elevated: '#E9F1ED',
    line: '#D9E2DC',
    text: '#1A2927',
    muted: '#61736F',
    green: '#207957',
    onGreen: '#FFFFFF',
    greenTint: '#DDEFE4',
    amber: '#A86A19',
    red: '#B34B52',
    blue: '#315EAB',
  };
}
