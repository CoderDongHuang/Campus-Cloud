package com.sharecampus.auth.service;

/** A school adapter returns the stable subject from the authenticated user-info endpoint. */
public interface SchoolIdentityProvider {
    String exchange(String code, String verifier);
}
