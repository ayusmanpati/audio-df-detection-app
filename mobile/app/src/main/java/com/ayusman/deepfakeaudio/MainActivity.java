package com.ayusman.deepfakeaudio;

import android.Manifest;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Log;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.ayusman.deepfakeaudio.api.ApiClient;
import com.ayusman.deepfakeaudio.api.ApiService;
import com.ayusman.deepfakeaudio.databinding.ActivityMainBinding;
import com.ayusman.deepfakeaudio.model.PredictionResponse;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final int REQUEST_RECORD_PERMISSION = 200;
    private static final String AUDIO_MIME_TYPE = "audio/*";
    private static final String MULTIPART_FILE_FIELD = "file";
    private static final String DEFAULT_FILE_NAME = "uploaded_audio";

    private ActivityMainBinding binding;
    private AudioRecord audioRecord;
    private Thread recordingThread;
    private String recordFile;
    private boolean isRecording;
    private ApiService apiService;

    private static final int SAMPLE_RATE = 16000;
    private static final int CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO;
    private static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;

    private final ActivityResultLauncher<String> audioPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null) {
                    Toast.makeText(this, "No audio file selected", Toast.LENGTH_SHORT).show();
                    return;
                }

                MultipartBody.Part audioPart = createAudioPartFromUri(uri);
                if (audioPart == null) {
                    showUploadError("Failed to get file");
                    return;
                }

                uploadAudioFile(audioPart);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollContent, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(0, bars.top, 0, bars.bottom);
            return windowInsets;
        });

        apiService = ApiClient.createService(getString(R.string.api_base_url));
        recordFile = new File(getExternalCacheDir(), "recorded_audio.wav").getAbsolutePath();

        binding.btnUpload.setOnClickListener(v -> audioPickerLauncher.launch(AUDIO_MIME_TYPE));
        binding.btnRecord.setOnClickListener(v -> toggleRecording());
    }

    private void toggleRecording() {
        if (isRecording) {
            stopRecording();
            return;
        }

        if (hasRecordPermission()) {
            startRecording();
        } else {
            requestRecordPermission();
        }
    }

    private boolean hasRecordPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestRecordPermission() {
        ActivityCompat.requestPermissions(
                this,
                new String[]{Manifest.permission.RECORD_AUDIO},
                REQUEST_RECORD_PERMISSION
        );
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_RECORD_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startRecording();
            } else {
                Toast.makeText(this, "Permissions Denied", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private MultipartBody.Part createAudioPartFromUri(Uri uri) {
        File file = copyUriToCache(uri);
        if (file == null || !file.exists()) {
            return null;
        }

        String mimeType = getContentResolver().getType(uri);
        return createAudioPart(file, mimeType == null || mimeType.isEmpty() ? AUDIO_MIME_TYPE : mimeType);
    }

    private MultipartBody.Part createAudioPartFromFile(File file) {
        if (file == null || !file.exists()) {
            return null;
        }

        return createAudioPart(file, "audio/wav");
    }

    private MultipartBody.Part createAudioPart(File file, String mimeType) {
        RequestBody requestFile = RequestBody.create(file, MediaType.parse(mimeType));
        return MultipartBody.Part.createFormData(MULTIPART_FILE_FIELD, file.getName(), requestFile);
    }

    private File copyUriToCache(Uri uri) {
        File tempFile = new File(getCacheDir(), getFileName(uri));

        try (InputStream inputStream = getContentResolver().openInputStream(uri);
             OutputStream outputStream = new FileOutputStream(tempFile)) {
            if (inputStream == null) {
                return null;
            }

            byte[] buffer = new byte[1024];
            int length;
            while ((length = inputStream.read(buffer)) > 0) {
                outputStream.write(buffer, 0, length);
            }

            return tempFile;
        } catch (Exception e) {
            Log.e(TAG, "Failed to copy selected audio", e);
            return null;
        }
    }

    private String getFileName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (nameIndex != -1) {
                    return cursor.getString(nameIndex);
                }
            }
        }

        return DEFAULT_FILE_NAME;
    }

    private void startRecording() {
        int bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT);

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        audioRecord = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT, bufferSize);

        audioRecord.startRecording();
        isRecording = true;
        binding.btnRecord.setText(R.string.stop_recording);
        binding.btnRecord.setIconTintResource(android.R.color.holo_red_light);
        
        Toast.makeText(this, "Recording started...", Toast.LENGTH_SHORT).show();

        recordingThread = new Thread(() -> {
            File pcmFile = new File(getCacheDir(), "temp.pcm");
            try (FileOutputStream os = new FileOutputStream(pcmFile)) {
                byte[] data = new byte[bufferSize];
                while (isRecording) {
                    int read = audioRecord.read(data, 0, bufferSize);
                    if (read != AudioRecord.ERROR_INVALID_OPERATION && read != AudioRecord.ERROR_BAD_VALUE) {
                        os.write(data, 0, read);
                    }
                }
            } catch (IOException e) {
                Log.e(TAG, "Error writing PCM data", e);
            }
        });
        recordingThread.start();
    }

    private void stopRecording() {
        if (audioRecord == null) return;
        isRecording = false;

        audioRecord.stop();
        audioRecord.release();
        audioRecord = null;
        binding.btnRecord.setText(R.string.record_audio);
        binding.btnRecord.setIconTintResource(android.R.color.white);

        try {
            recordingThread.join();
            File pcmFile = new File(getCacheDir(), "temp.pcm");
            File wavFile = new File(recordFile);
            copyPcmToWav(pcmFile, wavFile);
            uploadAudioFile(createAudioPartFromFile(wavFile));
        } catch (Exception e) {
            Log.e(TAG, "Error stopping recording", e);
            showUploadError("Failed to save recording");
        }
    }

    private void copyPcmToWav(File pcmFile, File wavFile) throws IOException {
        long totalAudioLen = pcmFile.length();
        long totalDataLen = totalAudioLen + 36;
        long sampleRate = SAMPLE_RATE;
        int channels = 1;
        long byteRate = 16 * SAMPLE_RATE * channels / 8;

        byte[] data = new byte[1024];

        try (FileInputStream in = new FileInputStream(pcmFile);
             FileOutputStream out = new FileOutputStream(wavFile)) {
            writeWavHeader(out, totalAudioLen, totalDataLen, sampleRate, channels, byteRate);
            int length;
            while ((length = in.read(data)) != -1) {
                out.write(data, 0, length);
            }
        }
    }

    private void writeWavHeader(FileOutputStream out, long totalAudioLen, long totalDataLen, long sampleRate, int channels, long byteRate) throws IOException {
        byte[] header = new byte[44];
        header[0] = 'R'; header[1] = 'I'; header[2] = 'F'; header[3] = 'F';
        header[4] = (byte) (totalDataLen & 0xff);
        header[5] = (byte) ((totalDataLen >> 8) & 0xff);
        header[6] = (byte) ((totalDataLen >> 16) & 0xff);
        header[7] = (byte) ((totalDataLen >> 24) & 0xff);
        header[8] = 'W'; header[9] = 'A'; header[10] = 'V'; header[11] = 'E';
        header[12] = 'f'; header[13] = 'm'; header[14] = 't'; header[15] = ' ';
        header[16] = 16; header[17] = 0; header[18] = 0; header[19] = 0;
        header[20] = 1; header[21] = 0;
        header[22] = (byte) channels; header[23] = 0;
        header[24] = (byte) (sampleRate & 0xff);
        header[25] = (byte) ((sampleRate >> 8) & 0xff);
        header[26] = (byte) ((sampleRate >> 16) & 0xff);
        header[27] = (byte) ((sampleRate >> 24) & 0xff);
        header[28] = (byte) (byteRate & 0xff);
        header[29] = (byte) ((byteRate >> 8) & 0xff);
        header[30] = (byte) ((byteRate >> 16) & 0xff);
        header[31] = (byte) ((byteRate >> 24) & 0xff);
        header[32] = (byte) (channels * 2); header[33] = 0;
        header[34] = 16; header[35] = 0;
        header[36] = 'd'; header[37] = 'a'; header[38] = 't'; header[39] = 'a';
        header[40] = (byte) (totalAudioLen & 0xff);
        header[41] = (byte) ((totalAudioLen >> 8) & 0xff);
        header[42] = (byte) ((totalAudioLen >> 16) & 0xff);
        header[43] = (byte) ((totalAudioLen >> 24) & 0xff);
        out.write(header, 0, 44);
    }

    private void uploadAudioFile(MultipartBody.Part audioPart) {
        setLoading(true);
        apiService.predictAudio(audioPart).enqueue(new Callback<PredictionResponse>() {
            @Override
            public void onResponse(Call<PredictionResponse> call, Response<PredictionResponse> response) {
                setLoading(false);
                if (response.isSuccessful() && response.body() != null) {
                    updatePredictionResult(response.body());
                } else {
                    String errorMsg = "Error: " + response.code();
                    try {
                        if (response.errorBody() != null) {
                            String errorBody = response.errorBody().string();
                            Log.e(TAG, "Error body: " + errorBody);
                            errorMsg += " - " + errorBody;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Failed to read error body", e);
                    }
                    showUploadError(errorMsg);
                }
            }

            @Override
            public void onFailure(Call<PredictionResponse> call, Throwable t) {
                setLoading(false);
                showUploadError("Failed: " + t.getMessage());
                Log.e(TAG, "Upload failed", t);
            }
        });
    }

    private void updatePredictionResult(PredictionResponse predictionResponse) {
        binding.cardResult.setVisibility(View.VISIBLE);
        binding.cardResult.startAnimation(AnimationUtils.loadAnimation(this, R.anim.fade_in));
        String result = predictionResponse.getResult();
        binding.tvResult.setText(result);
        String confidence = predictionResponse.getConfidence();
        if (confidence != null && !confidence.isEmpty()) {
            binding.tvTimeTaken.setText(String.format("Latency: %s | Confidence: %s", predictionResponse.getTimeTaken(), confidence));
        } else {
            binding.tvTimeTaken.setText(String.format("Latency: %s", predictionResponse.getTimeTaken()));
        }

        String reason = predictionResponse.getReason();
        if (reason != null && !reason.isEmpty()) {
            binding.tvReason.setText(reason);
            binding.tvReason.setVisibility(View.VISIBLE);
        } else {
            binding.tvReason.setText(getString(R.string.reason_placeholder));
            binding.tvReason.setVisibility(View.GONE);
        }

        // Color coding based on result
        if (result != null) {
            String lowerResult = result.toLowerCase();
            if (lowerResult.contains("real") || lowerResult.contains("human")) {
                binding.cardResult.setStrokeColor(ContextCompat.getColor(this, android.R.color.holo_green_light));
                binding.tvResult.setTextColor(ContextCompat.getColor(this, android.R.color.holo_green_light));
            } else if (lowerResult.contains("fake") || lowerResult.contains("spoof") || lowerResult.contains("ai")) {
                binding.cardResult.setStrokeColor(ContextCompat.getColor(this, android.R.color.holo_red_light));
                binding.tvResult.setTextColor(ContextCompat.getColor(this, android.R.color.holo_red_light));
            } else {
                binding.cardResult.setStrokeColor(ContextCompat.getColor(this, R.color.primary));
                binding.tvResult.setTextColor(ContextCompat.getColor(this, android.R.color.white));
            }
        }
    }

    private void showUploadError(String message) {
        binding.cardResult.setVisibility(View.VISIBLE);
        binding.tvResult.setText("Analysis Failed");
        binding.tvTimeTaken.setText(message);
        binding.tvReason.setText(getString(R.string.reason_placeholder));
        binding.tvReason.setVisibility(View.GONE);
    }

    private void setLoading(boolean isLoading) {
        if (isLoading) {
            binding.progressBar.setVisibility(View.VISIBLE);
            binding.progressBar.startAnimation(AnimationUtils.loadAnimation(this, R.anim.fade_in));
            binding.cardResult.setVisibility(View.GONE);
        } else {
            binding.progressBar.setVisibility(View.GONE);
        }
        binding.btnUpload.setEnabled(!isLoading);
        binding.btnRecord.setEnabled(!isLoading);
    }
}
