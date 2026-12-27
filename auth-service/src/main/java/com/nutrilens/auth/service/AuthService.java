package com.nutrilens.auth.service;

import com.nutrilens.auth.dto.AuthResponseDTO;
import com.nutrilens.auth.dto.ChangePasswordRequestDTO;
import com.nutrilens.auth.dto.ClientRequestMetadata;
import com.nutrilens.auth.dto.GoogleAuthRequestDTO;
import com.nutrilens.auth.dto.LoginRequestDTO;
import com.nutrilens.auth.dto.LogoutRequestDTO;
import com.nutrilens.auth.dto.OtpRequestResponseDTO;
import com.nutrilens.auth.dto.RefreshTokenRequestDTO;
import com.nutrilens.auth.dto.RegisterRequestDTO;
import com.nutrilens.auth.dto.UpdateAccountInfoRequestDTO;
import com.nutrilens.auth.dto.UpdateProfileRequestDTO;
import com.nutrilens.auth.dto.VerifyRegistrationOtpRequestDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;

public interface AuthService {
    default AuthResponseDTO login(LoginRequestDTO request) {
        return login(request, ClientRequestMetadata.unknown());
    }
    AuthResponseDTO login(LoginRequestDTO request, ClientRequestMetadata metadata);

    default AuthResponseDTO register(RegisterRequestDTO request) {
        return register(request, ClientRequestMetadata.unknown());
    }
    AuthResponseDTO register(RegisterRequestDTO request, ClientRequestMetadata metadata);

    OtpRequestResponseDTO requestRegistrationOtp(RegisterRequestDTO request);

    default AuthResponseDTO verifyRegistrationOtp(VerifyRegistrationOtpRequestDTO request) {
        return verifyRegistrationOtp(request, ClientRequestMetadata.unknown());
    }
    AuthResponseDTO verifyRegistrationOtp(VerifyRegistrationOtpRequestDTO request, ClientRequestMetadata metadata);

    default AuthResponseDTO authenticateWithGoogle(GoogleAuthRequestDTO request) {
        return authenticateWithGoogle(request, ClientRequestMetadata.unknown());
    }
    AuthResponseDTO authenticateWithGoogle(GoogleAuthRequestDTO request, ClientRequestMetadata metadata);

    default AuthResponseDTO refreshToken(RefreshTokenRequestDTO request) {
        return refreshToken(request, ClientRequestMetadata.unknown());
    }
    AuthResponseDTO refreshToken(RefreshTokenRequestDTO request, ClientRequestMetadata metadata);

    default void logout(String username, String authorizationHeader, LogoutRequestDTO request) {
        logout(username, authorizationHeader, request, ClientRequestMetadata.unknown());
    }
    void logout(String username, String authorizationHeader, LogoutRequestDTO request, ClientRequestMetadata metadata);

    AuthResponseDTO getCurrentUser(String username);
    AuthResponseDTO updateProfile(String username, UpdateProfileRequestDTO request);
    AuthResponseDTO updateAccountInfo(String username, UpdateAccountInfoRequestDTO request);

    default void changePassword(String username, ChangePasswordRequestDTO request) {
        changePassword(username, request, ClientRequestMetadata.unknown());
    }
    void changePassword(String username, ChangePasswordRequestDTO request, ClientRequestMetadata metadata);
    UserSummaryDTO getUserSummary(String username);
    UserSummaryDTO getUserSummaryById(Long id);
    long countActiveUsers();
}
