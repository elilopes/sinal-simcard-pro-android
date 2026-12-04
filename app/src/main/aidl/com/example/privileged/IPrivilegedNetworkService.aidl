package com.example.privileged;

interface IPrivilegedNetworkService {
    String executeShellCommand(String command) = 1;
    void destroy() = 16777114;
}
