package com.ayusman.deepfakeaudio.model;

import com.google.gson.annotations.SerializedName;

public class PredictionResponse {

    @SerializedName("result")
    private String result;

    @SerializedName("time_taken")
    private String timeTaken;

    @SerializedName("confidence")
    private String confidence;

    @SerializedName("reason")
    private String reason;

    public String getResult() {
        return result;
    }

    public void setResult(String result) {
        this.result = result;
    }

    public String getTimeTaken() {
        return timeTaken;
    }

    public void setTimeTaken(String timeTaken) {
        this.timeTaken = timeTaken;
    }

    public String getConfidence() {
        return confidence;
    }

    public void setConfidence(String confidence) {
        this.confidence = confidence;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
