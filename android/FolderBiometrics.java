package ru.dram.tabel;


final class FolderBiometrics {
    private final MainActivity host;

    FolderBiometrics(MainActivity host) { this.host = host; }

    private android.os.CancellationSignal biometric;
    private void authenticationResult(int token, boolean success) {
        host.evaluate("window.folderAuth?.(" + token + "," + success + ")");
    }

    @android.annotation.TargetApi(28)
    void authenticate(int token) {
        if (biometric != null) biometric.cancel();
        android.os.CancellationSignal signal = new android.os.CancellationSignal();
        biometric = signal;
        try {
            android.hardware.biometrics.BiometricPrompt prompt =
                new android.hardware.biometrics.BiometricPrompt.Builder(host)
                    .setTitle("Открыть защищённую папку")
                    .setNegativeButton("Отмена", host.getMainExecutor(), (dialog, which) -> authenticationResult(token, false))
                    .build();
            prompt.authenticate(signal, host.getMainExecutor(),
                new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult result) {
                        authenticationResult(token, true);
                    }
                    @Override public void onAuthenticationError(int code, CharSequence error) {
                        authenticationResult(token, false);
                    }
                });
        } catch (RuntimeException error) { authenticationResult(token, false); }
    }

    @SuppressWarnings("deprecation")
    boolean supportsBiometric() {
        if (android.os.Build.VERSION.SDK_INT < 28) return false;
        if (android.os.Build.VERSION.SDK_INT == 28)
            return host.getPackageManager().hasSystemFeature("android.hardware.fingerprint") ||
                   host.getPackageManager().hasSystemFeature("android.hardware.biometrics.face");
        android.hardware.biometrics.BiometricManager manager =
            host.getSystemService(android.hardware.biometrics.BiometricManager.class);
        if (manager == null) return false;
        if (android.os.Build.VERSION.SDK_INT >= 30)
            return manager.canAuthenticate(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK) == 0;
        return manager.canAuthenticate() == 0;
    }

    void cancel() {
        if (biometric != null) biometric.cancel();
    }
}
