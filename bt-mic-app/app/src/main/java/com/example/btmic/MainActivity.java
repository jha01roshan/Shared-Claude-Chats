package com.example.btmic;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Phone microphone -> selected Bluetooth headphone. Nothing else. */
public class MainActivity extends Activity {
    private static final int REQ_PERMS = 1;
    private static final int RATE = 44100;

    private TextView status;
    private Button pickButton, stopButton;
    private Thread worker;
    private volatile boolean running;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(48, 48, 48, 48);
        root.setBackgroundColor(Color.WHITE);

        status = new TextView(this);
        status.setTextSize(26);
        status.setGravity(Gravity.CENTER);
        status.setTextColor(Color.BLACK);
        status.setText("Tap the button and choose the headphone");
        root.addView(status, new LinearLayout.LayoutParams(-1, 0, 1f));

        pickButton = new Button(this);
        pickButton.setTextSize(28);
        pickButton.setText("Choose headphone");
        pickButton.setOnClickListener(v -> onPickClicked());
        root.addView(pickButton, new LinearLayout.LayoutParams(-1, 0, 1f));

        stopButton = new Button(this);
        stopButton.setTextSize(28);
        stopButton.setText("Stop");
        stopButton.setEnabled(false);
        stopButton.setOnClickListener(v -> { stopStreaming(); setStatus("Stopped"); });
        root.addView(stopButton, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
    }

    private void onPickClicked() {
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.BLUETOOTH_CONNECT);
        if (need.isEmpty()) showDeviceList();
        else requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code != REQ_PERMS) return;
        for (int r : results)
            if (r != PackageManager.PERMISSION_GRANTED) {
                setStatus("Permission needed. Tap the button and allow.");
                return;
            }
        showDeviceList();
    }

    private void showDeviceList() {
        BluetoothAdapter adapter = ((BluetoothManager) getSystemService(BLUETOOTH_SERVICE)).getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            setStatus("Turn on Bluetooth first");
            return;
        }
        final List<BluetoothDevice> devices = new ArrayList<>(adapter.getBondedDevices());
        if (devices.isEmpty()) {
            setStatus("No paired Bluetooth devices. Pair the headphone in phone settings first.");
            return;
        }
        String[] names = new String[devices.size()];
        for (int i = 0; i < names.length; i++) {
            String n = devices.get(i).getName();
            names[i] = n != null ? n : devices.get(i).getAddress();
        }
        new AlertDialog.Builder(this)
                .setTitle("Choose headphone")
                .setItems(names, (d, which) -> startStreaming(devices.get(which)))
                .show();
    }

    private AudioDeviceInfo findOutput(String address) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (address.equalsIgnoreCase(d.getAddress())) return d;
        }
        return null;
    }

    private void startStreaming(BluetoothDevice device) {
        stopStreaming();
        final String label = device.getName() != null ? device.getName() : device.getAddress();
        final AudioDeviceInfo out = findOutput(device.getAddress());
        if (out == null) {
            setStatus(label + " is not connected. Connect it in Bluetooth settings, then try again.");
            return;
        }
        running = true;
        pickButton.setText("Change headphone");
        stopButton.setEnabled(true);
        setStatus("Speak now.\nSending to " + label);

        worker = new Thread(() -> {
            AudioRecord rec = null;
            AudioTrack track = null;
            try {
                int minIn = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                int minOut = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                rec = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minIn * 2);
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(minOut * 2)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                        .build();
                track.setPreferredDevice(out);
                rec.startRecording();
                track.play();
                short[] buf = new short[minIn / 2];
                while (running) {
                    int n = rec.read(buf, 0, buf.length);
                    if (n > 0) track.write(buf, 0, n);
                }
            } catch (Exception e) {
                running = false;
                runOnUiThread(() -> setStatus("Error: " + e.getMessage()));
            } finally {
                if (rec != null) { try { rec.stop(); } catch (Exception ignored) {} rec.release(); }
                if (track != null) { try { track.stop(); } catch (Exception ignored) {} track.release(); }
            }
        }, "mic-to-bt");
        worker.start();
    }

    private void stopStreaming() {
        running = false;
        if (worker != null) {
            try { worker.join(1000); } catch (InterruptedException ignored) {}
            worker = null;
        }
        stopButton.setEnabled(false);
        pickButton.setText("Choose headphone");
    }

    private void setStatus(String s) { status.setText(s); }

    @Override
    protected void onDestroy() {
        running = false;
        super.onDestroy();
    }
}
