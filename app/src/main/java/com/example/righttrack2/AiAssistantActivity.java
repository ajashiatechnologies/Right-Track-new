package com.example.righttrack2;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.android.volley.Request;
import com.android.volley.toolbox.StringRequest;
import com.android.volley.toolbox.Volley;

import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.Locale;

public class AiAssistantActivity extends AppCompatActivity {

    private static final int REQ_RECORD_AUDIO = 3001;

    // Change this to your running AI backend (render/koyeb/etc)
    private static final String AI_ENDPOINT = "http://192.168.29.238:5000/ask_ai";

    private EditText inputQuery;
    private ImageButton btnSend;
    private ImageButton btnVoice;        // google-style mic icon
    private ProgressBar progressBar;
    private TextView outputText;

    private final ActivityResultLauncher<Intent> speechLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result != null && result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    ArrayList<String> matches = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    if (matches != null && matches.size() > 0) {
                        String spoken = matches.get(0);
                        inputQuery.setText(spoken);
                        inputQuery.setSelection(spoken.length());
                        // optionally auto-send after voice capture:
                        askAI(spoken);
                    } else {
                        Toast.makeText(AiAssistantActivity.this, "No speech recognized", Toast.LENGTH_SHORT).show();
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ai_assistant);

        inputQuery = findViewById(R.id.inputQuery);
        btnSend = findViewById(R.id.btnSend);
        btnVoice = findViewById(R.id.btnVoice);
        progressBar = findViewById(R.id.progressBar);
        outputText = findViewById(R.id.outputText);

        progressBar.setVisibility(View.GONE);

        btnSend.setOnClickListener(v -> {
            String q = inputQuery.getText().toString().trim();
            if (TextUtils.isEmpty(q)) {
                Toast.makeText(AiAssistantActivity.this, "Please type a question", Toast.LENGTH_SHORT).show();
                return;
            }
            askAI(q);
        });

        btnVoice.setOnClickListener(v -> {
            // request runtime permission if not granted
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
            } else {
                startVoiceCapture();
            }
        });
    }

    private void startVoiceCapture() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Ask: \"Which platform is train 16205 at Chennai Central?\"");
        try {
            speechLauncher.launch(intent);
        } catch (ActivityNotFoundException ex) {
            Toast.makeText(this, "Speech recognition not available on this device.", Toast.LENGTH_SHORT).show();
        }
    }

    private void askAI(String q) {
        progressBar.setVisibility(View.VISIBLE);
        outputText.setText("");

        JSONObject body = new JSONObject();
        try {
            body.put("query", q);
        } catch (Exception ignored) {}

        StringRequest req = new StringRequest(Request.Method.POST, AI_ENDPOINT,
                response -> {
                    progressBar.setVisibility(View.GONE);
                    try {
                        JSONObject obj = new JSONObject(response);
                        if (obj.optBoolean("ok")) {
                            outputText.setText(obj.optString("response"));
                        } else {
                            outputText.setText("Error: " + obj.optString("error"));
                        }
                    } catch (Exception e) {
                        outputText.setText("Parse error: " + e.getMessage());
                    }
                },
                error -> {
                    progressBar.setVisibility(View.GONE);
                    String msg = error == null ? "Unknown network error" : error.toString();
                    outputText.setText("Network error: " + msg);
                }) {
            @Override
            public byte[] getBody() {
                try {
                    return body.toString().getBytes("utf-8");
                } catch (UnsupportedEncodingException e) {
                    return null;
                }
            }
            @Override
            public String getBodyContentType() {
                return "application/json; charset=utf-8";
            }
        };

        // add to queue
        Volley.newRequestQueue(this).add(req);
    }

    // handle runtime permission result
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startVoiceCapture();
            } else {
                Toast.makeText(this, "Microphone permission denied.", Toast.LENGTH_SHORT).show();
            }
        }
    }
}