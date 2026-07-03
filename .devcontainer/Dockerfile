# Use the official Microsoft Devcontainer Java image as the base
FROM mcr.microsoft.com/devcontainers/java:3-21-trixie

# Capture build-time arguments for the proxy
ARG HTTP_PROXY
ARG HTTPS_PROXY
ARG http_proxy
ARG https_proxy

# Update package lists using the build proxy and install Maven
RUN apt-get update && apt-get clean