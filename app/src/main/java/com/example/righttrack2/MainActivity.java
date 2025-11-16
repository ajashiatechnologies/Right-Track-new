package com.example.righttrack2;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.speech.RecognizerIntent;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.NetworkResponse;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.StringRequest;
import com.android.volley.toolbox.Volley;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.gson.Gson;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import android.widget.TextView;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


public class MainActivity extends AppCompatActivity {

    private static final int REQ_RECORD_AUDIO = 2001;


    private static final String BASE_API = "http://192.168.29.238:5000";
    private static final String ENDPOINT_STATION_SEARCH = BASE_API + "/station_search";
    private static final String ENDPOINT_DEPARTURES = BASE_API + "/departures";

    private MaterialAutoCompleteTextView sourceAutoComplete;
    private MaterialAutoCompleteTextView destinationAutoComplete;
    private MaterialButton btnSearch;
    private ImageButton btnOpenStationMap;                // new
    private MaterialCardView trainInfoCard;
    private TextView trainNameTv, trainNumberTv;
    private RecyclerView recyclerView;
    private TimetableAdapter adapter;
    private FloatingActionButton voiceButton;
    private SwipeRefreshLayout swipeRefresh;

    private RequestQueue requestQueue;
    private Gson gson;


    private final List<Station> lastStationResults = new ArrayList<>();
    private String sourceSelectedId = "";
    private String destSelectedId = "";

    private final Handler debounceHandler = new Handler();
    private Runnable pendingLookup = null;


    private final ActivityResultLauncher<Intent> startForVoice = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result != null && result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    ArrayList<String> matches = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    if (matches != null && matches.size() > 0) {
                        handleSpeechResult(matches.get(0));
                    } else {
                        Toast.makeText(this, "No speech recognized", Toast.LENGTH_SHORT).show();
                    }
                }
            });


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main); // your main layout

        ImageButton btnAI = findViewById(R.id.btnAI);

        btnAI.setOnClickListener(v -> {
            Intent i = new Intent(MainActivity.this, AiAssistantActivity.class);
            startActivity(i);
        });


        sourceAutoComplete = findViewById(R.id.sourceAutoComplete);
        destinationAutoComplete = findViewById(R.id.destinationAutoComplete);
        btnSearch = findViewById(R.id.btnSearch);
        btnOpenStationMap = findViewById(R.id.btnOpenStationMap); // new - ensure xml has this id
        trainInfoCard = findViewById(R.id.trainInfoCard);
        trainNameTv = findViewById(R.id.trainName);
        trainNumberTv = findViewById(R.id.trainNumber);
        recyclerView = findViewById(R.id.recyclerView);
        voiceButton = findViewById(R.id.voiceButton);
        swipeRefresh = findViewById(R.id.swipeRefresh);

        requestQueue = Volley.newRequestQueue(this);
        gson = new Gson();

        setupDropdowns();
        setupRecycler();
        setupSearchButton();
        setupVoiceButton();
        setupSwipeRefresh();
        setupAutocompleteListeners();


        btnOpenStationMap.setOnClickListener(v -> {

            String stationText = "";

            if (!TextUtils.isEmpty(sourceSelectedId)) {
                for (Station s : lastStationResults) {
                    if (s.id.equals(sourceSelectedId)) {
                        stationText = s.name; // human readable
                        break;
                    }
                }
            }

            if (TextUtils.isEmpty(stationText)) {

                stationText = safeText(sourceAutoComplete);
            }

            if (!TextUtils.isEmpty(stationText)) {
                Intent it = new Intent(MainActivity.this, StationMapActivity.class);
                it.putExtra("station", stationText);
                startActivity(it);
                return;
            }


            String lat = "13.0827"; // Chennai Central example
            String lon = "80.2707";
            Intent it2 = new Intent(MainActivity.this, StationMapActivity.class);
            it2.putExtra("lat", lat);
            it2.putExtra("lon", lon);
            startActivity(it2);
        });
    }

    private void setupDropdowns() {
        ArrayAdapter<String> emptyAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_dropdown_item_1line,
                new ArrayList<>()
        );
        sourceAutoComplete.setAdapter(emptyAdapter);
        destinationAutoComplete.setAdapter(emptyAdapter);

        sourceAutoComplete.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) sourceAutoComplete.showDropDown();
        });
        destinationAutoComplete.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) destinationAutoComplete.showDropDown();
        });

        sourceAutoComplete.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < lastStationResults.size()) {
                Station s = lastStationResults.get(position);
                sourceSelectedId = s.id;
                sourceAutoComplete.setText(s.name + " (" + s.code + ")");
            } else {
                sourceSelectedId = "";
            }
        });

        destinationAutoComplete.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < lastStationResults.size()) {
                Station s = lastStationResults.get(position);
                destSelectedId = s.id;
                destinationAutoComplete.setText(s.name + " (" + s.code + ")");
            } else {
                destSelectedId = "";
            }
        });
    }

    private void setupRecycler() {
        adapter = new TimetableAdapter(new ArrayList<>());
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);
        trainInfoCard.setVisibility(View.GONE);

        adapter.setOnItemClickListener((trainNo, trainName, trainUrl) -> {
            if (trainNo == null || trainNo.trim().isEmpty()) {
                Toast.makeText(MainActivity.this, "Train number not available", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent intent = new Intent(MainActivity.this, TrainDetailsActivity.class);
            intent.putExtra("train_no", trainNo);
            intent.putExtra("train_name", trainName);
            intent.putExtra("train_url", trainUrl);   // pass backend timetable url slug if available
            startActivity(intent);
        });
    }

    private void setupSwipeRefresh() {
        swipeRefresh.setOnRefreshListener(() -> swipeRefresh.setRefreshing(false));
    }

    private void setupSearchButton() {
        btnSearch.setOnClickListener(v -> {
            String srcId = sourceSelectedId;
            String dstId = destSelectedId;

            if (TextUtils.isEmpty(srcId)) {
                srcId = findStationIdByTypedText(
                        sourceAutoComplete.getText() == null
                                ? ""
                                : sourceAutoComplete.getText().toString()
                );
            }
            if (TextUtils.isEmpty(dstId)) {
                dstId = findStationIdByTypedText(
                        destinationAutoComplete.getText() == null
                                ? ""
                                : destinationAutoComplete.getText().toString()
                );
            }

            if (TextUtils.isEmpty(srcId)) {
                Toast.makeText(this, "Please select source station (from suggestions)", Toast.LENGTH_SHORT).show();
                return;
            }

            // If dest is not chosen, backend expects "0"
            fetchDepartures(srcId, TextUtils.isEmpty(dstId) ? "0" : dstId);
        });
    }

    private void setupVoiceButton() {
        voiceButton.setOnClickListener(v -> {
            Toast.makeText(this, "Speak: \"from <source> to <destination>\"", Toast.LENGTH_LONG).show();
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.RECORD_AUDIO},
                        REQ_RECORD_AUDIO
                );
            } else {
                startVoiceCapture();
            }
        });
    }

    private void startVoiceCapture() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        );
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Say: from <source> to <destination>");
        try {
            startForVoice.launch(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Speech recognition not available", Toast.LENGTH_SHORT).show();
        }
    }

    private void handleSpeechResult(String spoken) {
        if (spoken == null) return;
        String s = spoken.trim();
        if (!parseAndFillBoth(s)) {
            Toast.makeText(
                    this,
                    "Couldn't parse. Try: \"from Chennai Central to Tirupati\"",
                    Toast.LENGTH_LONG
            ).show();
            sourceAutoComplete.setText(s);
        } else {
            Toast.makeText(this, "Filled from voice", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean parseAndFillBoth(String s) {
        Pattern pFromTo = Pattern.compile("from\\s+(.+?)\\s+to\\s+(.+)", Pattern.CASE_INSENSITIVE);
        Matcher m = pFromTo.matcher(s);
        if (m.find()) {
            String src = m.group(1).trim();
            String dst = m.group(2).trim();
            sourceAutoComplete.setText(src);
            destinationAutoComplete.setText(dst);
            return true;
        }
        int idx = s.toLowerCase().indexOf(" to ");
        if (idx > 0) {
            String src = s.substring(0, idx).trim();
            String dst = s.substring(idx + 4).trim();
            if (!src.isEmpty() && !dst.isEmpty()) {
                sourceAutoComplete.setText(src);
                destinationAutoComplete.setText(dst);
                return true;
            }
        }
        String[] parts = s.split("\\s*-\\s*");
        if (parts.length == 2) {
            sourceAutoComplete.setText(parts[0].trim());
            destinationAutoComplete.setText(parts[1].trim());
            return true;
        }
        return false;
    }

    private void setupAutocompleteListeners() {
        sourceAutoComplete.addTextChangedListener(new SimpleTextWatcher() {
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                scheduleStationLookup(s == null ? "" : s.toString());
            }
        });

        destinationAutoComplete.addTextChangedListener(new SimpleTextWatcher() {
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                scheduleStationLookup(s == null ? "" : s.toString());
            }
        });
    }

    private void scheduleStationLookup(final String q) {
        if (pendingLookup != null) debounceHandler.removeCallbacks(pendingLookup);
        pendingLookup = () -> {
            if (q != null && q.trim().length() >= 2) lookupStations(q.trim());
        };
        debounceHandler.postDelayed(pendingLookup, 350);
    }


    private void lookupStations(final String query) {
        if (query == null || query.trim().isEmpty()) return;

        JSONObject body = new JSONObject();
        try { body.put("q", query); } catch (JSONException ignored) {}
        StringRequest req = new StringRequest(
                Request.Method.POST,
                ENDPOINT_STATION_SEARCH,
                response -> {
                    try {
                        JSONArray arr = new JSONArray(response);
                        lastStationResults.clear();
                        List<String> display = new ArrayList<>();
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.getJSONObject(i);
                            Station s = new Station(
                                    o.optString("id"),
                                    o.optString("code"),
                                    o.optString("name"),
                                    o.optString("full"),      // backend gives full
                                    o.optString("location")   // backend gives location
                            );
                            lastStationResults.add(s);
                            display.add(s.name + " (" + s.code + ")");
                        }
                        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                                MainActivity.this,
                                android.R.layout.simple_dropdown_item_1line,
                                display
                        );
                        sourceAutoComplete.setAdapter(adapter);
                        destinationAutoComplete.setAdapter(adapter);
                        if (sourceAutoComplete.hasFocus()) sourceAutoComplete.showDropDown();
                        if (destinationAutoComplete.hasFocus()) destinationAutoComplete.showDropDown();
                    } catch (JSONException e) {
                        e.printStackTrace();
                        Toast.makeText(
                                MainActivity.this,
                                "Parse error: " + e.getMessage(),
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                },
                error -> Toast.makeText(
                        MainActivity.this,
                        "Station search failed: " + volleyErrorMessage(error),
                        Toast.LENGTH_SHORT
                ).show()
        ) {
            @Override public byte[] getBody() {
                try { return body.toString().getBytes("utf-8"); }
                catch (UnsupportedEncodingException uee) { return null; }
            }
            @Override public String getBodyContentType() {
                return "application/json; charset=utf-8";
            }
        };

        requestQueue.add(req);
    }


    private void fetchDepartures(final String stationId, final String destIdOrZero) {
        if (stationId == null || stationId.trim().isEmpty()) {
            Toast.makeText(this, "Station id required", Toast.LENGTH_SHORT).show();
            return;
        }

        JSONObject body = new JSONObject();
        try {
            body.put("id", stationId);
            body.put("dest", destIdOrZero == null ? "0" : destIdOrZero);
        } catch (JSONException ignored) {}

        swipeRefresh.setRefreshing(true);

        StringRequest req = new StringRequest(
                Request.Method.POST,
                ENDPOINT_DEPARTURES,
                response -> {
                    swipeRefresh.setRefreshing(false);
                    try {
                        JSONArray arr = new JSONArray(response);
                        List<TimetableRow> rows = new ArrayList<>();
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject t = arr.getJSONObject(i);

                            String trainNo = t.optString("train_no");
                            String trainName = t.optString("name");
                            String from = t.optString("from");
                            String to = t.optString("to");
                            String platform = t.optString("platform");

                            // Backend currently maps `departure_time` <- arrival, `arrival_time` <- departure.
                            // To display correctly in UI:
                            String arrTime = t.optString("departure_time"); // actual ARRIVAL
                            String depTime = t.optString("arrival_time");   // actual DEPARTURE

                            String trainUrl = t.optString("train_url");     // from backend

                            String stationDisplay = trainName + " (" + trainNo + ")";
                            String detailsArr = (arrTime == null || arrTime.isEmpty()) ? "------" : arrTime;
                            String detailsDep = (depTime == null || depTime.isEmpty()) ? "------" : depTime;

                            rows.add(new TimetableRow(
                                    stationDisplay,
                                    detailsArr,
                                    detailsDep,
                                    "-",                                     // haltTime (not provided here)
                                    (platform == null || platform.isEmpty()) ? "-" : platform,
                                    "No",                                    // locoReverse not used
                                    trainNo == null ? "" : trainNo,
                                    trainName == null ? "" : trainName,
                                    trainUrl == null ? "" : trainUrl        // pass timetable link
                            ));
                        }

                        if (rows.size() > 0) {
                            // Build dynamic title/subtitle for the info card
                            String srcLabel = sourceAutoComplete.getText() != null
                                    ? sourceAutoComplete.getText().toString().trim()
                                    : "";
                            String dstLabel = destinationAutoComplete.getText() != null
                                    ? destinationAutoComplete.getText().toString().trim()
                                    : "";

                            String title;
                            String subtitle;

                            if (!TextUtils.isEmpty(dstLabel)) {
                                // Source + Destination search
                                title = "Trains from " + srcLabel + " to " + dstLabel;
                                subtitle = rows.size() + " train(s) found";
                            } else {
                                // Only source selected
                                title = "Departures from " + srcLabel;
                                subtitle = rows.size() + " train(s) found";
                            }

                            trainInfoCard.setVisibility(View.VISIBLE);
                            trainNameTv.setText(title);
                            trainNumberTv.setText(subtitle);

                            adapter.updateRows(rows);
                            recyclerView.scrollToPosition(0);
                        } else {
                            trainInfoCard.setVisibility(View.GONE);
                            adapter.updateRows(new ArrayList<>());
                            Toast.makeText(MainActivity.this, "No trains found", Toast.LENGTH_SHORT).show();
                        }
                    } catch (JSONException e) {
                        e.printStackTrace();
                        Toast.makeText(
                                MainActivity.this,
                                "Parse error: " + e.getMessage(),
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                },
                error -> {
                    swipeRefresh.setRefreshing(false);
                    Toast.makeText(
                            MainActivity.this,
                            "Departures request failed: " + volleyErrorMessage(error),
                            Toast.LENGTH_SHORT
                    ).show();
                }
        ) {
            @Override public byte[] getBody() {
                try { return body.toString().getBytes("utf-8"); }
                catch (UnsupportedEncodingException e) { return null; }
            }
            @Override public String getBodyContentType() {
                return "application/json; charset=utf-8";
            }
        };

        requestQueue.add(req);
    }

    private String findStationIdByTypedText(String typed) {
        if (typed == null) return "";
        typed = typed.trim().toLowerCase();

        for (Station s : lastStationResults) {
            if (s.name.toLowerCase().contains(typed)
                    || s.code.toLowerCase().equals(typed)
                    || (s.name + " (" + s.code + ")").toLowerCase().contains(typed)) {

                return s.id;
            }
        }
        return "";
    }

    private String volleyErrorMessage(com.android.volley.VolleyError error) {
        if (error == null) return "Unknown error";
        NetworkResponse nr = error.networkResponse;
        if (nr != null && nr.data != null) {
            try {
                return new String(nr.data, "utf-8");
            } catch (UnsupportedEncodingException e) {
                return error.toString();
            }
        }
        return error.toString();
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startVoiceCapture();
            } else {
                Toast.makeText(this, "Microphone permission denied.", Toast.LENGTH_SHORT).show();
            }
        }
    }



    private static class Station {
        final String id;
        final String code;
        final String name;
        final String full;
        final String location;
        Station(String id, String code, String name, String full, String location) {
            this.id = id;
            this.code = code;
            this.name = name;
            this.full = full;
            this.location = location;
        }
    }

    private abstract static class SimpleTextWatcher implements android.text.TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void afterTextChanged(android.text.Editable s) {}
    }

    // TimetableRow (expanded with train fields + trainUrl)
    static class TimetableRow {
        String station, arrives, departs, haltTime, platform, locoReverse;
        String trainNo, trainName;
        String trainUrl;

        TimetableRow(
                String station,
                String arrives,
                String departs,
                String haltTime,
                String platform,
                String locoReverse,
                String trainNo,
                String trainName,
                String trainUrl
        ) {
            this.station = station;
            this.arrives = arrives;
            this.departs = departs;
            this.haltTime = haltTime;
            this.platform = platform;
            this.locoReverse = locoReverse;
            this.trainNo = trainNo;
            this.trainName = trainName;
            this.trainUrl = trainUrl;
        }
    }

    // Adapter with click listener
    static class TimetableAdapter extends RecyclerView.Adapter<TimetableAdapter.RowVH> {
        private final List<TimetableRow> rows;
        private OnItemClickListener listener;

        interface OnItemClickListener {
            void onItemClick(String trainNo, String trainName, String trainUrl);
        }

        TimetableAdapter(List<TimetableRow> rows) { this.rows = rows; }

        void setOnItemClickListener(OnItemClickListener l) { this.listener = l; }

        void updateRows(List<TimetableRow> newRows) {
            rows.clear();
            rows.addAll(newRows);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public RowVH onCreateViewHolder(@NonNull android.view.ViewGroup parent, int viewType) {
            android.widget.LinearLayout ll = new android.widget.LinearLayout(parent.getContext());
            ll.setOrientation(android.widget.LinearLayout.VERTICAL);
            int pad = (int) (12 * parent.getContext().getResources().getDisplayMetrics().density);
            ll.setPadding(pad, pad, pad, pad);

            TextView stationTv = new TextView(parent.getContext());
            stationTv.setId(View.generateViewId());
            stationTv.setTextSize(16);
            stationTv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);

            TextView detailsTv = new TextView(parent.getContext());
            detailsTv.setId(View.generateViewId());
            detailsTv.setTextSize(14);
            detailsTv.setTextColor(0xFF666666);

            ll.addView(stationTv);
            ll.addView(detailsTv);

            final RowVH vh = new RowVH(ll, stationTv, detailsTv);

            ll.setOnClickListener(v -> {
                int pos = vh.getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < rows.size() && listener != null) {
                    TimetableRow tr = rows.get(pos);
                    listener.onItemClick(
                            tr.trainNo != null ? tr.trainNo : "",
                            tr.trainName != null ? tr.trainName : "",
                            tr.trainUrl != null ? tr.trainUrl : ""
                    );
                }
            });

            return vh;
        }

        @Override
        public void onBindViewHolder(@NonNull RowVH holder, int position) {
            TimetableRow r = rows.get(position);
            holder.stationTv.setText(r.station);
            String details = "Arrives: " + r.arrives
                    + "  |  Departs: " + r.departs
                    + "  |  Platform: " + r.platform;
            holder.detailsTv.setText(details);
        }

        @Override public int getItemCount() { return rows.size(); }

        static class RowVH extends RecyclerView.ViewHolder {
            TextView stationTv, detailsTv;
            RowVH(@NonNull View itemView, TextView stationTv, TextView detailsTv) {
                super(itemView);
                this.stationTv = stationTv;
                this.detailsTv = detailsTv;
            }
        }
    }

    // helper to safely get text from MaterialAutoCompleteTextView
    private String safeText(MaterialAutoCompleteTextView v) {
        return v != null && v.getText() != null ? v.getText().toString().trim() : "";
    }
}