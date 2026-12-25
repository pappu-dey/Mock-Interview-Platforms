# PrepPilot — Android API Integration Documentation

This document describes the **actual existing Spring Boot backend** for **PrepPilot (Mock Interview Platform)**, scoped specifically to **Login, Sign Up, Forgot Password, User Profile, and Home Dashboard** integration for a native Android app using **Java, XML, Retrofit, and JWT authentication**.

> **Base URLs**
> - **Production:** `https://main-mock-interview-platforms-pappus-workspace.light-cloud.io`
> - **Local Development (Android Emulator):** `http://10.0.2.2:8080`
> - **Local Development (Physical Device on same LAN):** `http://<YOUR_LOCAL_IP>:8080`

---

## 1. Authentication & JWT Mechanism

### 1.1 Overview
- **Stateless Authentication:** Spring Security is configured with `SessionCreationPolicy.STATELESS` (`SecurityConfig.java`). No HTTP sessions or cookies are used.
- **Token Type:** `HS256` signed JWT (`JwtService.java`).
- **JWT Subject (`sub`):** The user's `email`.
- **Default Expiration:** `86400000` ms (**24 hours**, configurable via `jwt.expiration`).
- **Account Active Check:** `CustomUserDetailsService` and `JwtAuthenticationFilter` verify `user.getActive() == true` (`account_active` column). Disabled accounts are rejected.

### 1.2 Required Headers
For all **public** endpoints (`/api/auth/**`):
```http
Content-Type: application/json
Accept: application/json
```

For all **protected** endpoints (`/api/profile`, `/api/dashboard/**`):
```http
Authorization: Bearer <jwt_token>
Content-Type: application/json
Accept: application/json
```

### 1.3 User Roles & Permissions
Defined in `com.mockinterview.mock_interview.entity.Role`:
| Role Enum | Spring Authority | Access Scope (Relevant to This Guide) |
|---|---|---|
| `STUDENT` | `ROLE_STUDENT` | Can register, log in, reset password, read/update own profile, read own dashboard. |
| `COMPANY` | `ROLE_COMPANY` | Can register, log in, reset password, read/update own profile, read own dashboard. |
| `ADMIN` | `ROLE_ADMIN` | Full access including `POST/PUT/DELETE` on `/api/companies/**` and `/api/questions/**`. |

`SecurityConfig.java` rules:
- `/api/auth/**` → `permitAll()` (no JWT required)
- `/api/profile`, `/api/dashboard/**` → `authenticated()` (any valid active JWT)

---

## 2. Authentication Endpoints

### 2.1 Sign Up — `POST /api/auth/register`
Creates a new user in the `users` table (with BCrypt-hashed password) and automatically creates an empty linked row in the `profiles` table (`full_name = ""`).

- **Auth Required:** No (Public)
- **Controller:** `AuthController.register`

#### Request DTO (`RegisterRequest`)
| Field | Java Type | Required | Notes |
|---|---|---|---|
| `email` | `String` | Yes | Unique user email (`users.email`). |
| `password` | `String` | Yes | Plain-text password (hashed with BCrypt server-side). |
| `role` | `String` | Yes | Converted via `Role.valueOf(role.toUpperCase())`. Use `"STUDENT"` or `"COMPANY"`. |

#### Example Request JSON
```json
{
  "email": "student@example.com",
  "password": "Password123!",
  "role": "STUDENT"
}
```

#### Response DTO (`RegisterResponse`) — `200 OK`
| Field | Java Type | Description |
|---|---|---|
| `message` | `String` | Confirmation message. |

```json
{
  "message": "User Registered Successfully"
}
```

#### Failure Cases
- Duplicate email throws `RuntimeException("Email already exists")` → see [Error Handling](#5-http-status-codes--error-responses).
- Invalid `role` value throws `IllegalArgumentException` → HTTP `500`.

---

### 2.2 Login — `POST /api/auth/login`
Authenticates email + password via Spring Security `AuthenticationManager`, generates a signed JWT, and returns the token, role, and profile `fullName`.

- **Auth Required:** No (Public)
- **Controller:** `AuthController.login`

#### Request DTO (`LoginRequest`)
| Field | Java Type | Required | Notes |
|---|---|---|---|
| `email` | `String` | Yes | Registered email address. |
| `password` | `String` | Yes | User password. |

#### Example Request JSON
```json
{
  "email": "student@example.com",
  "password": "Password123!"
}
```

#### Response DTO (`LoginResponse`) — `200 OK`
| Field | Java Type | Description |
|---|---|---|
| `token` | `String` | Signed JWT Bearer token. Store securely (e.g., `EncryptedSharedPreferences`). |
| `message` | `String` | `"Login successful"` |
| `role` | `String` | `"STUDENT"`, `"COMPANY"`, or `"ADMIN"` |
| `fullName` | `String` | User's `full_name` from `profiles` table, or `""` if not set yet. |

```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJzdHVkZW50QGV4YW1wbGUuY29tIiwiaWF0IjoxNzAwMDAwMDAwLCJleHAiOjE3MDAwODY0MDB9.signature",
  "message": "Login successful",
  "role": "STUDENT",
  "fullName": "Arjun Sharma"
}
```

> **Important Android Note:** `email` is **not** returned in `LoginResponse`. Persist the `email` from the `LoginRequest` locally alongside `token`, `role`, and `fullName`.

---

### 2.3 Forgot Password — `POST /api/auth/forgot-password`
Resets the user's password directly by email.

- **Auth Required:** No (Public)
- **Controller:** `AuthController.forgotPassword`

#### Current Password Recovery Workflow
1. User enters their registered `email` and a `newPassword` in the Android Forgot Password screen.
2. App sends `POST /api/auth/forgot-password`.
3. Backend looks up `User` by `email` (`userRepository.findByEmail(email)`), encodes `newPassword` with BCrypt, and saves the updated `User`.
4. App receives `200 OK` and navigates the user back to the Login screen.

> **Security Note:** The current backend performs a **direct single-step reset** without OTP or email verification links. See [Missing APIs](#7-missing--recommended-apis) for recommended improvements.

#### Request DTO (`ForgotPasswordRequest`)
| Field | Java Type | Required | Notes |
|---|---|---|---|
| `email` | `String` | Yes | Registered user email. |
| `newPassword` | `String` | Yes | New password to set. |

#### Example Request JSON
```json
{
  "email": "student@example.com",
  "newPassword": "NewPassword123!"
}
```

#### Response DTO (`RegisterResponse`) — `200 OK`
```json
{
  "message": "Password reset successfully! You can now log in."
}
```

---

## 3. User Profile Endpoints

All profile endpoints resolve the user exclusively from the JWT (`@AuthenticationPrincipal UserDetails`), never from a client-supplied `userId`.

### 3.1 Get Profile — `GET /api/profile`
Returns the authenticated user's profile from the `profiles` table. If no profile row exists yet, returns a `ProfileDto` with `userId` populated and all other fields `null`.

- **Auth Required:** Yes (`Authorization: Bearer <token>`)
- **Controller:** `ProfileController.getProfile`

#### Response DTO (`ProfileDto`) — `200 OK`
| Field | Java Type | DB Column / Max Length | Nullable |
|---|---|---|---|
| `profileId` | `Integer` | `profile_id` (PK) | Yes (if not yet saved) |
| `userId` | `Integer` | `user_id` (FK) | No |
| `fullName` | `String` | `full_name` (VARCHAR 100) | Empty `""` if unset |
| `phone` | `String` | `phone` (VARCHAR 15) | Yes |
| `college` | `String` | `college` (VARCHAR 100) | Yes |
| `branch` | `String` | `branch` (VARCHAR 255) | Yes |
| `graduationYear` | `String` | `graduation_year` (VARCHAR 255) | Yes |
| `skills` | `String` | `skills` (TEXT) | Yes |
| `linkedinUrl` | `String` | `linkedin_url` (VARCHAR 255) | Yes |
| `leetcodeUrl` | `String` | `leetcode_url` (VARCHAR 255) | Yes |
| `githubUrl` | `String` | `github_url` (VARCHAR 255) | Yes |

```json
{
  "profileId": 12,
  "userId": 5,
  "fullName": "Arjun Sharma",
  "phone": "+919876543210",
  "college": "VIT University",
  "branch": "Computer Science",
  "graduationYear": "2026",
  "skills": "Java, Spring Boot, Android, MySQL",
  "linkedinUrl": "https://linkedin.com/in/arjun",
  "leetcodeUrl": "https://leetcode.com/arjun",
  "githubUrl": "https://github.com/arjun"
}
```

---

### 3.2 Create / Update Profile — `PUT /api/profile`
Creates or updates the authenticated user's profile.

- **Auth Required:** Yes (`Authorization: Bearer <token>`)
- **Controller:** `ProfileController.saveProfile`

#### Request Body (`ProfileDto`)
Send the editable fields (`profileId` and `userId` are ignored/overwritten server-side from the JWT):
```json
{
  "fullName": "Arjun Sharma",
  "phone": "+919876543210",
  "college": "VIT University",
  "branch": "Computer Science",
  "graduationYear": "2026",
  "skills": "Java, Spring Boot, Android, MySQL",
  "linkedinUrl": "https://linkedin.com/in/arjun",
  "leetcodeUrl": "https://leetcode.com/arjun",
  "githubUrl": "https://github.com/arjun"
}
```
> **Validation Tip for Android:** Enforce `phone.length() <= 15`, `college.length() <= 100`, and `fullName.length() <= 100` in your Android UI to avoid MySQL truncation errors.

#### Response (`200 OK`)
Returns the saved `ProfileDto` JSON (same structure as `GET /api/profile`).

---

## 4. Home Dashboard Endpoints

All dashboard endpoints extract the authenticated user from `SecurityContextHolder` (`DashboardController.resolveUserId()`). If unauthenticated, they return `401 Unauthorized`.

### 4.1 Dashboard Summary Stats — `GET /api/dashboard/stats`
Returns aggregated real-time stats, streaks, and activity counts for the authenticated user.

- **Auth Required:** Yes (`Authorization: Bearer <token>`)
- **Controller:** `DashboardController.getStats`

#### Response DTO (`DashboardStatsDto`) — `200 OK`
| Field | Java Type | Description |
|---|---|---|
| `fullName` | `String` | User's `full_name` from `profiles`, or `""` if not set. |
| `totalInterviews` | `int` | Total interview sessions for the user. |
| `averageScore` | `double` | Average score (rounded to 1 decimal place), `0.0` if none. |
| `questionsSolved` | `int` | Total solved practice questions. |
| `currentStreak` | `int` | Current consecutive active days (Asia/Kolkata timezone). |
| `longestStreak` | `int` | Best consecutive active days streak achieved. |
| `totalActiveDays` | `int` | Total unique calendar days with qualifying activity. |
| `mockTestsCompleted` | `int` | Total completed mock tests. |
| `totalActivities` | `int` | Cumulative qualifying activities (solved questions + mock tests). |
| `weeklyChange` | `String` | Activity delta vs last week, e.g. `"+4 this wk"` or `"-2 this wk"`. |

```json
{
  "fullName": "Arjun Sharma",
  "totalInterviews": 3,
  "averageScore": 82.5,
  "questionsSolved": 18,
  "currentStreak": 4,
  "longestStreak": 7,
  "totalActiveDays": 12,
  "mockTestsCompleted": 3,
  "totalActivities": 21,
  "weeklyChange": "+5 this wk"
}
```

---

### 4.2 Performance Chart Data — `GET /api/dashboard/chart-data`
Returns category-wise scores for the Home Dashboard bar chart. Returns an empty array `[]` for new users with no answers or scored sessions.

- **Auth Required:** Yes (`Authorization: Bearer <token>`)
- **Controller:** `DashboardController.getChartData`

#### Response (`200 OK`) — `List<Map<String, Object>>`
| Field | Java Type | Description |
|---|---|---|
| `label` | `String` | Short category label (e.g., `"Aptitude"`, `"Reasoning"`, `"Verbal"`, `"Tech"`, `"SQL"`). |
| `height` | `int` | Normalized bar height (`30`–`100` for answer-derived categories; `10`–`100` for session fallback). |
| `score` | `int` | Rounded average score (present when derived from `Answer` records). |
| `color` | `String` | Color token (may be CSS variable like `"var(--accent)"` or hex like `"#C97F4A"`). |

```json
[
  {
    "label": "Aptitude",
    "height": 84,
    "score": 84,
    "color": "var(--accent)"
  },
  {
    "label": "SQL",
    "height": 75,
    "score": 75,
    "color": "#EFE2D3"
  }
]
```
> **Android Chart Note:** Because `color` can contain web CSS variables (`"var(--accent)"`, `"var(--accent-light)"`), **do not pass `color` directly to `Color.parseColor()`** on Android. Map or use your own Android theme palette.

---

### 4.3 Upcoming Scheduled Interviews — `GET /api/dashboard/upcoming`
Returns future scheduled `InterviewSession` items (`startTime > now`). Returns `[]` if none are scheduled.

- **Auth Required:** Yes (`Authorization: Bearer <token>`)
- **Controller:** `DashboardController.getUpcoming`

#### Response (`200 OK`) — `List<Map<String, Object>>`
| Field | Java Type | Description |
|---|---|---|
| `sessionId` | `Integer` | Session ID. |
| `title` | `String` | e.g., `"TCS Interview"` or `"Mock Interview"`. |
| `subtitle` | `String` | Role name, e.g., `"Software Engineer"`. |
| `time` | `String` | `"HH:mm"` format or `"Upcoming"`. |
| `initials` | `String` | 2-letter uppercase company initials. |
| `color` | `String` | Hex color string (e.g., `"#3C6FBB"`). |

```json
[
  {
    "title": "TCS Interview",
    "subtitle": "Software Engineer",
    "time": "14:30",
    "initials": "TC",
    "color": "#3C6FBB",
    "sessionId": 45
  }
]
```

---

### 4.4 Company Readiness — `GET /api/dashboard/companies-readiness`
Returns readiness scores for target companies (TCS, Infosys, Wipro, Accenture) derived from the user's average session/answer score.

- **Auth Required:** Yes (`Authorization: Bearer <token>`)
- **Controller:** `DashboardController.getCompaniesReadiness`

#### Response (`200 OK`) — `List<Map<String, Object>>`
| Field | Java Type | Description |
|---|---|---|
| `name` | `String` | Company name (`"TCS"`, `"Infosys"`, `"Wipro"`, `"Accenture"`). |
| `role` | `String` | Target role title. |
| `readiness` | `int` | `0` if no activity, otherwise `10`–`99`. |
| `status` | `String` | `"Not Started"`, `"In Progress"`, or `"Ready"` (`>= 75`). |
| `logoBg` | `String` | Hex color string (e.g., `"#3C6FBB"`). |
| `initials` | `String` | Company initials. |

```json
[
  {
    "name": "TCS",
    "role": "Software Engineer",
    "readiness": 85,
    "status": "Ready",
    "logoBg": "#3C6FBB",
    "initials": "TCS"
  }
]
```

---

## 5. HTTP Status Codes & Error Responses

> **Important Backend Fact:** There is currently **no global `@RestControllerAdvice`** for Auth or Profile endpoints. Unhandled `RuntimeException`s in `UserServiceImpl` or `ProfileController` fall through to Spring Boot's default error handler.

| HTTP Status | When It Occurs | Response Body Format |
|---|---|---|
| `200 OK` | Request succeeded. | Endpoint DTO / JSON array |
| `401 Unauthorized` | Missing/invalid/expired JWT on protected routes, bad credentials on `/login`, or `DashboardController` unauthenticated. | Spring Security empty body or Spring default error JSON:<br>`{"timestamp":"...","status":401,"error":"Unauthorized","path":"..."}` |
| `403 Forbidden` | Valid JWT lacks required role, or Spring Security rejects anonymous access on protected routes without `AuthenticationEntryPoint`. | Empty body or Spring default error JSON |
| `500 Internal Server Error` | Unhandled `RuntimeException` (e.g., `"Email already exists"`, `"No user found with email: ..."`, invalid `role` enum). | Spring Boot default error JSON:<br>`{"timestamp":"...","status":500,"error":"Internal Server Error","path":"..."}` |

### Recommended Android Error Handling
1. Check `response.code() == 401 || response.code() == 403` in an OkHttp `Interceptor` or Retrofit callback → clear stored JWT and navigate to `LoginActivity`.
2. For non-2xx responses on `/api/auth/register`, `/api/auth/login`, and `/api/auth/forgot-password`, parse `message` if present, otherwise map by HTTP status + user-friendly fallback (e.g., `401` on login → `"Invalid email or password"`).

---

## 6. Complete Android Authentication & Navigation Workflow

### 6.1 App Launch (Splash / Launcher Activity)
1. Check `TokenManager.getToken()` (stored in `EncryptedSharedPreferences`).
2. **No token:** Navigate to `LoginActivity`.
3. **Token exists:** Navigate to `MainActivity` (Home Dashboard) and immediately call `GET /api/dashboard/stats`.
   - If `GET /api/dashboard/stats` returns `401` or `403` (expired/invalid token), clear `TokenManager` and redirect to `LoginActivity`.

### 6.2 Login Flow (`LoginActivity`)
1. Validate `email` and `password` locally.
2. Call `POST /api/auth/login`.
3. On `200 OK`:
   - Save `token`, `role`, `fullName`, and the entered `email` in `TokenManager`.
   - Navigate to `MainActivity` (Home Dashboard) and clear back stack.

### 6.3 Sign Up Flow (`RegisterActivity`)
1. Validate `email`, `password`, `confirmPassword`, and `role` (`"STUDENT"` or `"COMPANY"`).
2. Call `POST /api/auth/register`.
3. On `200 OK`: Show `response.getMessage()` and navigate to `LoginActivity`.

### 6.4 Forgot Password Flow (`ForgotPasswordActivity`)
1. Validate `email`, `newPassword`, `confirmPassword`.
2. Call `POST /api/auth/forgot-password`.
3. On `200 OK`: Show `response.getMessage()` and return to `LoginActivity`.

### 6.5 Home Dashboard & Profile Flow (`MainActivity` / Fragments)
- **Home Dashboard:**
  - Greet user with `fullName` from `DashboardStatsDto` (fallback to `"Welcome"` or email prefix if `fullName` is empty).
  - Fetch in parallel:
    1. `GET /api/dashboard/stats`
    2. `GET /api/dashboard/chart-data`
    3. `GET /api/dashboard/upcoming`
    4. `GET /api/dashboard/companies-readiness`
- **User Profile:**
  - On open: Call `GET /api/profile` to populate form fields.
  - On Save: Call `PUT /api/profile` with updated `ProfileDto`; update cached `fullName` in `TokenManager` so the Home Dashboard greeting updates immediately.
- **Logout:**
  - Clear `TokenManager` (`token`, `role`, `email`, `fullName`) and navigate to `LoginActivity` with `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK`.

---

## 7. Missing / Recommended APIs

The following endpoints do **not** currently exist in the Spring Boot backend and may be needed as the Android app matures:

1. **Global Exception Handler (`@RestControllerAdvice`):**
   - Currently, duplicate email (`register`) and missing email (`forgot-password`) throw `RuntimeException` → HTTP `500` without a structured error message. Returning `409 Conflict` / `404 Not Found` / `400 Bad Request` with `{"message": "..."}` is recommended.
2. **Current User Endpoint (`GET /api/auth/me`):**
   - No endpoint exists to validate an existing JWT on app launch and return `{ userId, email, role, fullName }` without loading dashboard stats.
3. **JWT Refresh Endpoint (`POST /api/auth/refresh`):**
   - Tokens expire after 24 hours (`86400000` ms) with no refresh token mechanism.
4. **Secure OTP / Email Verification for Password Reset:**
   - `POST /api/auth/forgot-password` currently resets the password directly with just `email` + `newPassword` without OTP/email verification.
5. **Authenticated Change Password (`POST /api/auth/change-password`):**
   - No endpoint exists for a logged-in user to change their password by verifying their current password.
6. **Server-Side Logout (`POST /api/auth/logout`):**
   - Logout is currently client-side only (deleting the JWT from device storage).
7. **Account Deletion (`DELETE /api/auth/account`):**
   - Not implemented yet (may be required for Google Play Store account-deletion policy).
