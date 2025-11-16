package com.example.righttrack2;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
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
import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;

public class StationMapActivity extends AppCompatActivity implements StationPoiAdapter.OnPoiClickListener {

    private WebView mapWebView;
    private RecyclerView poiRecycler;
    private ProgressBar progressBar;
    private StationPoiAdapter adapter;
    private List<StationPoi> poiList = new ArrayList<>();


    private static final String BASE_MAP_API = "http://192.168.29.238:5000";
    private static final String ENDPOINT_MAP = BASE_MAP_API + "/station_map";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_station_map);

        mapWebView = findViewById(R.id.mapWebView);
        poiRecycler = findViewById(R.id.poiRecycler);
        progressBar = findViewById(R.id.mapProgress);

        adapter = new StationPoiAdapter(poiList, this);
        poiRecycler.setLayoutManager(new LinearLayoutManager(this));
        poiRecycler.setAdapter(adapter);

        // Configure WebView for embedded Leaflet
        WebSettings ws = mapWebView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        mapWebView.setWebViewClient(new WebViewClient());

        // get station name or lat/lon from Intent
        String stationName = getIntent().getStringExtra("station");
        String lat = getIntent().getStringExtra("lat");
        String lon = getIntent().getStringExtra("lon");

        if (stationName != null && !stationName.isEmpty()) {
            loadStation(stationName, null, null);
        } else if (lat != null && lon != null) {
            loadStation(null, lat, lon);
        } else {
            Toast.makeText(this, "No station provided", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void loadStation(String station, String lat, String lon) {
        progressBar.setVisibility(View.VISIBLE);

        String url;
        if (station != null && !station.isEmpty()) {
            // escape spaces
            url = ENDPOINT_MAP + "?station=" + Uri.encode(station) + "&radius=800";
        } else {
            url = ENDPOINT_MAP + "?lat=" + Uri.encode(lat) + "&lon=" + Uri.encode(lon) + "&radius=800";
        }

        StringRequest req = new StringRequest(Request.Method.GET, url,
                response -> {
                    progressBar.setVisibility(View.GONE);
                    try {
                        JSONObject obj = new JSONObject(response);
                        if (!obj.optBoolean("success", false)) {
                            Toast.makeText(StationMapActivity.this, "API error: " + obj.optString("error"), Toast.LENGTH_LONG).show();
                            return;
                        }
                        JSONObject center = obj.optJSONObject("center");
                        double centerLat = center != null ? center.optDouble("lat", 0.0) : 0.0;
                        double centerLon = center != null ? center.optDouble("lon", 0.0) : 0.0;

                        JSONArray pois = obj.optJSONArray("pois");
                        poiList.clear();
                        if (pois != null) {
                            for (int i = 0; i < pois.length(); i++) {
                                JSONObject p = pois.getJSONObject(i);
                                StationPoi sp = new StationPoi(
                                        p.optLong("id"),
                                        p.optString("name"),
                                        p.optString("type"),
                                        p.optDouble("lat"),
                                        p.optDouble("lon"),
                                        p.optBoolean("emergency", false)
                                );
                                poiList.add(sp);
                            }
                        }
                        adapter.notifyDataSetChanged();

                        // Build JS-friendly JSON of markers and inject into WebView HTML
                        String markersJson = buildMarkersJson(centerLat, centerLon, poiList);
                        String html = buildLeafletHtml(markersJson);
                        mapWebView.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);

                    } catch (JSONException e) {
                        e.printStackTrace();
                        Toast.makeText(StationMapActivity.this, "Parse error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                },
                error -> {
                    progressBar.setVisibility(View.GONE);
                    String msg = volleyErrorMessage(error);
                    Toast.makeText(StationMapActivity.this, "Request failed: " + msg, Toast.LENGTH_LONG).show();
                });


        Volley.newRequestQueue(this).add(req);
    }

    private String buildMarkersJson(double centerLat, double centerLon, List<StationPoi> list) {
        // build JSON string with center + markers
        try {
            JSONObject root = new JSONObject();
            root.put("center_lat", centerLat);
            root.put("center_lon", centerLon);
            JSONArray arr = new JSONArray();
            for (StationPoi p : list) {
                JSONObject o = new JSONObject();
                o.put("id", p.id);
                o.put("name", p.name);
                o.put("type", p.type);
                o.put("lat", p.lat);
                o.put("lon", p.lon);
                o.put("emergency", p.emergency);
                arr.put(o);
            }
            root.put("markers", arr);
            return root.toString();
        } catch (JSONException e) {
            return "{}";
        }
    }


    private String buildLeafletHtml(String markersJson) {

        return "<!doctype html>\n" +
                "<html>\n" +
                "<head>\n" +
                "  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n" +
                "  <link rel=\"stylesheet\" href=\"https://unpkg.com/leaflet@1.9.4/dist/leaflet.css\" />\n" +
                "  <style>html,body,#map { height: 100%; margin:0; padding:0 } .legend { background:white;padding:8px;border-radius:6px; }</style>\n" +
                "</head>\n" +
                "<body>\n" +
                "<div id=\"map\"></div>\n" +
                "<script src=\"https://unpkg.com/leaflet@1.9.4/dist/leaflet.js\"></script>\n" +
                "<script>\n" +
                "  const data = " + markersJson + ";\n" +
                "  const center = [data.center_lat || 13.0827, data.center_lon || 80.2707];\n" +
                "  const map = L.map('map').setView(center, 16);\n" +
                "  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom: 19, attribution: '© OSM'}).addTo(map);\n" +
                "  function mkIcon(color) { return L.divIcon({className: 'custom-marker', html: '<div style=\"background:'+color+';width:20px;height:20px;border-radius:50%;box-shadow:0 0 4px rgba(0,0,0,0.4)\"></div>', iconSize:[20,20], iconAnchor:[10,10]}); }\n" +
                "  data.markers.forEach(function(m){\n" +
                "    const col = m.emergency ? '#e53935' : '#2b8aef';\n" +
                "    const marker = L.marker([m.lat, m.lon], {icon: mkIcon(col)}).addTo(map);\n" +
                "    const title = (m.name && m.name.length>0) ? m.name : (m.type || 'POI');\n" +
                "    marker.bindPopup('<b>'+title+'</b><br/>'+m.type+'<br/><button onclick=\"openExternal('+m.lat+','+m.lon+')\">Open in Maps</button>');\n" +
                "  });\n" +
                "  function openExternal(lat, lon){ window.location = 'geo:'+lat+','+lon+'?q='+lat+','+lon; }\n" +
                "</script>\n" +
                "</body>\n" +
                "</html>";
    }

    private String volleyErrorMessage(com.android.volley.VolleyError error) {
        if (error == null) return "Unknown";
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

    // Adapter callback — user clicked on a POI row
    @Override
    public void onPoiClicked(@NonNull StationPoi poi) {
        // Launch external maps for directions
        String uri = "geo:" + poi.lat + "," + poi.lon + "?q=" + UriEncode(poi.lat, poi.lon, poi.name);
        Intent it = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
        // prefer Google Maps
        it.setPackage("com.google.android.apps.maps");
        if (it.resolveActivity(getPackageManager()) == null) {
            // fallback to generic
            it = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
        }
        startActivity(it);
    }

    private String UriEncode(double lat, double lon, String name) {
        try {
            return Uri.encode(name + "@" + lat + "," + lon);
        } catch (Exception e) {
            return lat + "," + lon;
        }
    }
}