interface CaptionAlternative {
  readonly transcript: string;
}

interface CaptionResult {
  readonly isFinal: boolean;
  readonly length: number;
  readonly [index: number]: CaptionAlternative;
}

interface CaptionResultEvent extends Event {
  readonly resultIndex: number;
  readonly results: CaptionResult[];
}

interface CaptionErrorEvent extends Event {
  readonly error: string;
}

export interface OnDeviceCaptionRecognition {
  lang: string;
  continuous: boolean;
  interimResults: boolean;
  processLocally: boolean;
  onresult: ((event: CaptionResultEvent) => void) | null;
  onerror: ((event: CaptionErrorEvent) => void) | null;
  onend: (() => void) | null;
  start(): void;
  stop(): void;
}

interface SpeechRecognitionConstructor {
  new (): OnDeviceCaptionRecognition;
  available?: (options: {
    langs: string[];
    processLocally: true;
  }) => Promise<string>;
}

type SpeechRecognitionWindow = Window & {
  SpeechRecognition?: SpeechRecognitionConstructor;
  webkitSpeechRecognition?: SpeechRecognitionConstructor;
};

function recognitionConstructor(): SpeechRecognitionConstructor | undefined {
  const speechWindow = window as SpeechRecognitionWindow;
  return speechWindow.SpeechRecognition ?? speechWindow.webkitSpeechRecognition;
}

export async function hasOnDeviceCaptionRecognition(language: string): Promise<boolean> {
  const Constructor = recognitionConstructor();
  if (!Constructor?.available) return false;
  return await Constructor.available({ langs: [language], processLocally: true }) === "available";
}

export async function createOnDeviceCaptionRecognition(
  language: string,
): Promise<OnDeviceCaptionRecognition | undefined> {
  const Constructor = recognitionConstructor();
  if (!Constructor || !await hasOnDeviceCaptionRecognition(language)) return undefined;
  const recognition = new Constructor();
  if (!("processLocally" in recognition)) return undefined;
  recognition.processLocally = true;
  recognition.lang = language;
  recognition.continuous = true;
  recognition.interimResults = true;
  return recognition;
}
