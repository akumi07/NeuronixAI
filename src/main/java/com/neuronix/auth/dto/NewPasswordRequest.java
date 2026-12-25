package com.neuronix.auth.dto;

import com.neuronix.validation.Password;


public record NewPasswordRequest(

        @Password
        String password

) {
}