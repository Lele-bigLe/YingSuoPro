package com.github.yingsuopro.service;

interface IMockLocation {
    void destroy() = 16777114;
    String selectedApp() = 1;
    boolean enable(String previous) = 2;
    boolean restore(String previous) = 3;
}
