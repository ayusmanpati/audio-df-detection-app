package com.ayusman.deepfakeaudio.api;

import com.ayusman.deepfakeaudio.model.PredictionResponse;

import okhttp3.MultipartBody;
import retrofit2.Call;
import retrofit2.http.Multipart;
import retrofit2.http.POST;
import retrofit2.http.Part;

public interface ApiService {
    @Multipart
    @POST("predict")
    Call<PredictionResponse> predictAudio(@Part MultipartBody.Part audioFile);
}
