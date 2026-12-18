package ru.dram.tabel;

import android.content.Intent;
import android.os.Bundle;

final class VoiceSearch {
    private final MainActivity host;

    VoiceSearch(MainActivity host) { this.host = host; }

    private android.speech.SpeechRecognizer recognizer;

    void listenOffline() {
        if (android.os.Build.VERSION.SDK_INT < 31 ||
                !android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(host)) {
            host.message("Для голосового поиска нужен Android 12 и офлайн-распознавание речи");
            return;
        }
        if (host.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0) {
            host.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 3);
            return;
        }
        if (recognizer != null) recognizer.destroy();
        recognizer = android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(host);
        recognizer.setRecognitionListener(new android.speech.RecognitionListener() {
            public void onReadyForSpeech(Bundle params) { host.message("Говорите"); }
            public void onBeginningOfSpeech() {}
            public void onRmsChanged(float rms) {}
            public void onBufferReceived(byte[] bytes) {}
            public void onEndOfSpeech() {}
            public void onError(int code) { host.message("Не удалось распознать речь. Проверьте офлайн-язык."); }
            public void onPartialResults(Bundle partial) {}
            public void onEvent(int type, Bundle params) {}
            public void onResults(Bundle result) {
                java.util.List<String> values = result.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (values != null && !values.isEmpty())
                    host.evaluate("window.voiceResult(" + org.json.JSONObject.quote(values.get(0)) + ")");
            }
        });
        Intent intent = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ru-RU");
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        recognizer.startListening(intent);
    }


    void destroy() {
        if (recognizer != null) recognizer.destroy();
        recognizer = null;
    }
}
