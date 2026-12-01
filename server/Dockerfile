# The assistant's server (ADR 0007). Built and run by compose.yaml, next to the model.
# Standard library only, but for the locked requirements.txt (cryptography, which signs the push's token: ADR 0019).
# --require-hashes installs exactly the locked wheels, or fails the build.
FROM python:3.13-slim

WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir --only-binary=:all: --require-hashes -r requirements.txt
COPY assistant/ assistant/
COPY prompts/ prompts/
COPY schemas/*.json schemas/

# Where the quota's counts live (#67): a volume in compose.yaml, which takes this folder's owner.
RUN mkdir /data && chown nobody /data

# Not root: the server needs no privileges.
USER nobody
EXPOSE 8080
CMD ["python", "-m", "assistant"]
