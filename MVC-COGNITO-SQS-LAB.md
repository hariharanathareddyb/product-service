# React, Spring MVC, Cognito, and SQS circuit breaker lab

Run the current Product Service as a local Spring MVC API. React signs in with Cognito. A separate read-only route calls SQS through Resilience4j. Product updates in this profile use a local PostgreSQL database, and the SQS producer and consumer are disabled in this profile.

## 1. Configure Amazon Cognito

Follow the Cognito setup section in [the shared React frontend guide](reactive-security-lab/README.md#cognito-setup). Use a public app client with Authorization Code and PKCE, allow `openid`, `products/read`, and `products/write`, and register the callback `http://localhost:5173/callback` and sign-out URL `http://localhost:5173/`.

Both sign-in buttons use the same lab client and request different scopes. Users who can use this client can request its allowed write scope. In a deployed multi-user app, enforce who can write using a trusted user permission such as Cognito group membership, in addition to the scope check.

## 2. Start the existing Spring MVC service locally

From the Product Service repository in Windows PowerShell with Docker Desktop running:

```powershell
$env:LAB_DB_PASSWORD = 'product-auth-lab-only'
docker run -d --name product-auth-db -p 127.0.0.1:5434:5432 -e POSTGRES_DB=productdb -e "POSTGRES_PASSWORD=$env:LAB_DB_PASSWORD" postgres:17
docker exec product-auth-db pg_isready -U postgres -d productdb
```

If the lab container already exists, use `docker start product-auth-db` and the same password. Wait for PostgreSQL to accept connections. The lab seeds Practice Keyboard as product ID 1 in a fresh database.

If your Windows AWS CLI already has a signed-in profile, check its identity and pass its temporary credentials to Java without printing them:

```powershell
aws sts get-caller-identity
$awsSession = aws configure export-credentials --format process | ConvertFrom-Json
$env:AWS_ACCESS_KEY_ID = $awsSession.AccessKeyId
$env:AWS_SECRET_ACCESS_KEY = $awsSession.SecretAccessKey
$env:AWS_SESSION_TOKEN = $awsSession.SessionToken
```

Use a temporary AWS identity authorized for `sqs:GetQueueAttributes` on `arn:aws:sqs:ap-southeast-2:200090082080:product-events-retry-lab`. If you use a named CLI profile, add `--profile YOUR_PROFILE` to both commands. Use your queue URL from the SQS console if it differs from the example.

```powershell
$env:COGNITO_ISSUER = 'https://cognito-idp.ap-southeast-2.amazonaws.com/ap-southeast-2_REPLACE_ME'
$env:COGNITO_CLIENT_ID = 'REPLACE_ME'
$env:SQS_QUEUE_URL = 'https://sqs.ap-southeast-2.amazonaws.com/200090082080/product-events-retry-lab'
$env:SQS_STATUS_ENABLED = 'true'
mvn spring-boot:run '-Dspring-boot.run.profiles=mvc-auth-lab' '-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC'
```

The lab API binds to `127.0.0.1:8084`. The JVM timezone argument uses UTC for the local Spring Boot process, avoiding PostgreSQL rejecting the `Asia/Calcutta` alias from Java on Windows. To practice Cognito alone, set `SQS_STATUS_ENABLED=false` and skip AWS CLI credential setup.

## 3. Run React

In a second terminal, enter `reactive-security-lab/frontend`. Copy `.env.example` to `.env.local` if you haven't already, and fill in the Cognito settings. Change these lines for the MVC and SQS lab:

```dotenv
VITE_API_ORIGIN=http://127.0.0.1:8084
VITE_PRODUCT_API_MODE=mvc
VITE_ENABLE_SQS_LAB=true
```

Run `npm install`, then `npm run dev` and open `http://localhost:5173/`. Try a read without a token (401), a read with a read token (200), and an update with a read token (403). Then sign in with read and write access and try an update (200).

## 4. Watch the circuit breaker

1. Sign in with read access and click **Check queue status**. Expect HTTP 200 with `AVAILABLE`, `CLOSED`, and an approximate number of visible messages. This reads queue attributes.
2. Click **Simulate SQS failure** repeatedly until the response shows `OPEN` (at most three simulated failures in a row). The lab returns HTTP 503 with `SQS_UNAVAILABLE` for a failed downstream call.
3. Immediately click **Check queue status**. Expect HTTP 503 with `CIRCUIT_OPEN`. The breaker rejects the call before reaching SQS.
4. Wait 30 seconds from when the breaker opened. Click **Check queue status**. This permits one real SQS probe. If it succeeds, expect HTTP 200 and `CLOSED`. Look for the `OPEN_TO_HALF_OPEN` and `HALF_OPEN_TO_CLOSED` transitions in the Spring logs.

The breaker covers queue status reads. The AWS SDK has a three-second call timeout. The simulation is enabled in the localhost lab profile.
