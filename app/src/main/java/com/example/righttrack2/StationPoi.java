package com.example.righttrack2;

public class StationPoi {
    public long id;
    public String name;
    public String type;
    public double lat;
    public double lon;
    public boolean emergency;

    public StationPoi(long id, String name, String type, double lat, double lon, boolean emergency) {
        this.id = id;
        this.name = name == null ? "" : name;
        this.type = type == null ? "" : type;
        this.lat = lat;
        this.lon = lon;
        this.emergency = emergency;
    }
}