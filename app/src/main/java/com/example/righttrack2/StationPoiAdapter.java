package com.example.righttrack2;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

public class StationPoiAdapter extends RecyclerView.Adapter<StationPoiAdapter.VH> {

    public interface OnPoiClickListener {
        void onPoiClicked(@NonNull StationPoi poi);
    }

    private final List<StationPoi> items;
    private final OnPoiClickListener listener;

    public StationPoiAdapter(List<StationPoi> items, OnPoiClickListener listener) {
        this.items = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_station_poi, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        StationPoi p = items.get(position);
        holder.title.setText(p.name.isEmpty() ? p.type : p.name);
        holder.sub.setText(p.type + " • " + String.format("%.5f, %.5f", p.lat, p.lon));
        holder.emergency.setVisibility(p.emergency ? View.VISIBLE : View.GONE);
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onPoiClicked(p);
        });
    }

    @Override
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView title, sub;
        ImageView emergency;
        VH(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.poiTitle);
            sub = itemView.findViewById(R.id.poiSub);
            emergency = itemView.findViewById(R.id.poiEmergency);
        }
    }
}