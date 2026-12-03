package com.garbigo.collection.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** The {success, message, data} envelope every garbigo-wallet-service endpoint answers with. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WalletApiResponse<T> {

    private boolean success;
    private String message;
    private T data;
}
