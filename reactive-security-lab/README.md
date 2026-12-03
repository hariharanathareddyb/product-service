# React and WebFlux security lab

React signs in through Cognito using Authorization Code with PKCE. WebFlux checks the access token on each request. Practice Keyboard is an in-memory record that resets on restart.

## Cognito setup

1. In Sydney, create or open a Cognito user pool. Set up a managed login domain and a test user who can sign in.
2. In the user pool's resource servers, add a resource server with identifier `products`, scope name `read`, and scope name `write`. The full scopes are `products/read` and `products/write`.
3. Create a public app client for a single-page application, with no client secret. In its login settings, enable Authorization Code grant and allow the `openid`, `products/read`, and `products/write` scopes. Set the callback URL to `http://localhost:5173/callback` and the sign-out URL to `http://localhost:5173/`.
4. Copy the app client ID, Cognito issuer URL, and managed login domain. The issuer looks like `https://cognito-idp.ap-southeast-2.amazonaws.com/ap-southeast-2_EXAMPLE`. The managed login domain is the separate URL ending in `.amazoncognito.com` if you use a Cognito domain. Use each URL in its matching setting, without a trailing slash.

Both sign-in buttons use the same public app client and request different scopes to demonstrate the API checks. Anyone who can use this lab client can request its allowed write scope. A real application must also enforce who is eligible to write, for example by checking a trusted Cognito group claim on the server.

## Run locally

Open PowerShell in the `reactive-security-lab` folder. Start the backend (Java 17 or later, Maven):

```powershell
$env:COGNITO_ISSUER = 'https://cognito-idp.ap-southeast-2.amazonaws.com/ap-southeast-2_REPLACE_ME'
$env:COGNITO_CLIENT_ID = 'REPLACE_ME'
mvn -f backend/pom.xml spring-boot:run
```

In a second terminal, from the same folder, prepare the React app (Node.js 22.12+ recommended, with npm):

```powershell
cd frontend
Copy-Item .env.example .env.local
```

Open `.env.local` and replace the Cognito issuer, client ID and managed login domain placeholders. Save, then run:

```powershell
npm install
npm run dev
```

Open `http://localhost:5173/` and try:

| In React | Expected API result |
| --- | --- |
| Read without a token | 401 |
| Sign in with read access, then read with a token | 200 |
| With the same read token, update the price | 403 |
| Sign out, sign in with read and write access, then update the price | 200, with the updated price |

The API listens on port 8083 and permits requests from the React origin. The browser sends the Cognito **access token** in the Authorization header, and the backend checks the signature, issuer, time claims, token type, app client ID, and required scope.
