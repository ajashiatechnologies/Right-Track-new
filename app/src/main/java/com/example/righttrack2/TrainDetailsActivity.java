package com.example.righttrack2;

import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.volley.NetworkResponse;
import com.android.volley.Request;
import com.android.volley.toolbox.StringRequest;
import com.android.volley.toolbox.Volley;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class TrainDetailsActivity extends AppCompatActivity {
    private static final String BASE_API = "http://192.168.29.238:5000";

    private TextView tvTrainName, tvTrainNo;
    private RecyclerView rvDetails;
    private ProgressBar progressBar;
    private DetailAdapter adapter;

    private String trainNameGlobal = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_train_details);

        androidx.appcompat.widget.Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        tvTrainName = findViewById(R.id.tvTrainName);
        tvTrainNo = findViewById(R.id.tvTrainNo);
        rvDetails = findViewById(R.id.rvDetails);
        progressBar = findViewById(R.id.progressBar);

        rvDetails.setLayoutManager(new LinearLayoutManager(this));

        String trainNo = getIntent().getStringExtra("train_no");
        String trainName = getIntent().getStringExtra("train_name");
        String trainUrl = getIntent().getStringExtra("train_url");

        trainNameGlobal = (trainName != null && !trainName.trim().isEmpty())
                ? trainName
                : "Train";

        tvTrainNo.setText(trainNo != null ? trainNo : "-");
        tvTrainName.setText(trainName != null ? trainName : "Train Timetable");

        adapter = new DetailAdapter(new ArrayList<>(), trainNameGlobal);
        rvDetails.setAdapter(adapter);

        if (trainUrl == null || trainUrl.trim().isEmpty()) {
            Toast.makeText(this, "Timetable link not available for this train", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        fetchTimetable(trainUrl.trim());
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    private void fetchTimetable(String trainUrl) {
        progressBar.setVisibility(View.VISIBLE);

        String url = BASE_API + "/timetable";

        JSONObject body = new JSONObject();
        try {
            body.put("train_url", trainUrl);
        } catch (Exception ignored) {}

        StringRequest req = new StringRequest(
                Request.Method.POST,
                url,
                response -> {
                    progressBar.setVisibility(View.GONE);
                    try {
                        JSONArray arr = new JSONArray(response);
                        List<DetailRow> rows = new ArrayList<>();
                        Set<String> seen = new HashSet<>();

                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.getJSONObject(i);
                            String code = o.optString("code", "");
                            String stationName = o.optString("station_name", "");
                            String arrives = o.optString("arrives", "");
                            String departs = o.optString("departs", "");
                            String platform = o.optString("platform", "");

                            // 🔹 Skip header row like "Code | Station Name | Arrive | Departs | PF"
                            if ("code".equalsIgnoreCase(code)
                                    || "station name".equalsIgnoreCase(stationName)
                                    || "arrive".equalsIgnoreCase(arrives)
                                    || "arrives".equalsIgnoreCase(arrives)) {
                                continue;
                            }

                            String stationDisplay = stationName;
                            if (!code.isEmpty()) {
                                stationDisplay = code + " - " + stationName;
                            }

                            String key = stationDisplay + "|" + arrives + "|" + departs + "|" + platform;
                            if (seen.contains(key)) {
                                continue;
                            }
                            seen.add(key);

                            rows.add(new DetailRow(
                                    stationDisplay,
                                    arrives,
                                    departs,
                                    "",
                                    platform,
                                    ""
                            ));
                        }

                        if (rows.isEmpty()) {
                            Toast.makeText(TrainDetailsActivity.this, "No timetable data found", Toast.LENGTH_SHORT).show();
                        }
                        adapter.updateRows(rows);

                    } catch (Exception ex) {
                        ex.printStackTrace();
                        Toast.makeText(TrainDetailsActivity.this, "Parse error: " + ex.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                },
                error -> {
                    progressBar.setVisibility(View.GONE);
                    Toast.makeText(TrainDetailsActivity.this, "Network error: " + volleyErrorMessage(error), Toast.LENGTH_LONG).show();
                }
        ) {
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

        Volley.newRequestQueue(this).add(req);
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

    static class DetailRow {
        String station, arrives, departs, halt, platform, loco;
        DetailRow(String station, String arrives, String departs, String halt, String platform, String loco) {
            this.station = station;
            this.arrives = arrives;
            this.departs = departs;
            this.halt = halt;
            this.platform = platform;
            this.loco = loco;
        }
    }

    static class DetailAdapter extends RecyclerView.Adapter<DetailAdapter.VH> {
        private final List<DetailRow> rows;
        private final String trainName;

        DetailAdapter(List<DetailRow> rows, String trainName) {
            this.rows = rows;
            this.trainName = trainName;
        }

        void updateRows(List<DetailRow> newRows) {
            rows.clear();
            rows.addAll(newRows);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull android.view.ViewGroup parent, int viewType) {
            View v = android.view.LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_timetable_row, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            DetailRow r = rows.get(position);
            holder.tvStation.setText(r.station);
            holder.tvArrives.setText(r.arrives);
            holder.tvDeparts.setText(r.departs);
            holder.tvHalt.setText(
                    (trainName != null && !trainName.trim().isEmpty())
                            ? trainName
                            : "-"
            );
            holder.tvPlatform.setText(
                    (r.platform == null || r.platform.isEmpty()) ? "-" : ("PF " + r.platform)
            );
        }

        @Override public int getItemCount() { return rows.size(); }

        static class VH extends RecyclerView.ViewHolder {
            TextView tvStation, tvArrives, tvDeparts, tvHalt, tvPlatform;
            VH(@NonNull View itemView) {
                super(itemView);
                tvStation = itemView.findViewById(R.id.tvStation);
                tvArrives = itemView.findViewById(R.id.tvArrives);
                tvDeparts = itemView.findViewById(R.id.tvDeparts);
                tvHalt = itemView.findViewById(R.id.tvHalt);
                tvPlatform = itemView.findViewById(R.id.tvPlatform);
            }
        }
    }
}
