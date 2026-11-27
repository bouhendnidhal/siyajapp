\# Project — Android Digital Protection Companion



Act as an expert React Native developer and Android software architect. Build a complete, functional, lightweight Android application that protects users from suspicious, dangerous, and adult websites using DNS filtering and a customizable floating companion.



\## 1. Technical requirements



\- Android only for the first version.

\- React Native with TypeScript.

\- Prefer existing, maintained React Native libraries.

\- Avoid custom Kotlin or Java code whenever possible. Use native modules only when required for Android system-level functionality.

\- Use React Native CLI or a native-capable development environment, not Expo Go.

\- Use AsyncStorage for application settings and local risk history.

\- Use local JSON or TXT files for domain blocklists.

\- Completely free dependencies and services.

\- No AI, backend, SQL, SQLite, Firebase, authentication, paid APIs, subscriptions, or external servers.

\- No root access required.



\## 2. DNS filtering and website protection



Implement a functional local DNS-filtering VPN using Android VpnService through a suitable native module.



Use reliable, freely available domain blocklists with compatible licenses to classify domains into four categories:



\- \*\*Safe:\*\* Allow access without displaying anything.

\- \*\*Suspicious:\*\* Display a floating warning without blocking access.

\- \*\*Dangerous:\*\* Block access and display two options: "Leave website" or "Continue anyway".

\- \*\*Adult content:\*\* Automatically block access without offering a bypass option.



Use separate blocklists for adult content, phishing, malware, and suspicious domains.



Support temporary exceptions for dangerous non-adult domains. Never treat unknown domains as automatically dangerous or guaranteed safe.



Preserve normal internet connectivity and implement efficient DNS caching and optional free blocklist updates.



\## 3. Floating protection companion



Implement a system-level floating overlay similar to Messenger Chat Heads, visible above browsers and supported applications.



The floating companion must:



\- Appear automatically when a risky domain is detected.

\- Appear on the left or right edge of the screen.

\- Display contextual warning messages.

\- Be draggable without unnecessarily obstructing the screen.

\- Use lightweight animations and different expressions according to the risk level.

\- Remain visible while the risky browsing session is active, whenever technically detectable.

\- Automatically disappear when the session ends or after a reasonable fallback timeout.

\- Work even when the React Native application is closed, subject to Android background execution restrictions.



Example messages:



\- "Hey! Where are you going?"

\- "Are you sure about this website?"

\- "Be careful, this website looks suspicious."

\- "Stop! This website may harm your device."

\- "This content has been blocked."



The overlay must be a real Android system overlay, not a component restricted to the React Native application.



\## 4. Floating companion customization



Create a dedicated customization section inside Settings.



Allow the user to:



\- Choose between several built-in companion characters, such as a bear, robot, cat, ghost, or shield.

\- Import a custom image from the phone gallery.

\- Choose the companion's size: small, medium, or large.

\- Choose its default position: left or right.

\- Enable or disable animations.

\- Preview the companion and its warning messages directly inside Settings.

\- Restore default appearance.



Use local PNG, WebP, SVG, or Lottie assets where appropriate. Store imported images in persistent local application storage.



Customization must affect the actual system overlay, not just the in-app preview.



Save all customization preferences locally without requiring an account or internet connection.



\## 5. First launch and permissions



Create a simple onboarding experience that explains the application and guides the user through the required Android permissions:



\- VPN authorization.

\- Display over other applications.

\- Notification permission where required.

\- Background operation and battery optimization guidance when necessary.



Explain why each permission is needed.



After the required permissions are granted, automatically activate protection without additional configuration.



Use a foreground service with a persistent protection notification. Handle application closure, device restarts, network changes, permission revocation, and service interruptions according to Android restrictions.



\## 6. Application screens



\### Onboarding

\- Short introduction.

\- Permission setup.

\- Protection activation.



\### Home

\- Active or inactive protection status.

\- Enable/disable protection toggle.

\- Number of blocked domains.

\- Number of warnings.

\- Current selected companion.

\- Access to history and settings.



\### Risk History

\- Record only suspicious, dangerous, and adult domain detection events.

\- Display domain name, date, time, risk category, and action taken.

\- Filter events by category.

\- Delete individual records or clear all history.

\- Store history locally using AsyncStorage and JSON.

\- Limit history size and avoid duplicate events caused by repeated DNS requests.

\- Never record normal browsing activity.



\### Settings

\- Companion customization.

\- Position, size, and animation preferences.

\- Blocklist update status.

\- Protection preferences.

\- Permission status.

\- Privacy information.



\## 7. UI/UX design



Create a modern, minimal, professional, human-designed mobile interface.



\- Clean typography and consistent spacing.

\- Neutral colors with green, amber, and red for protection states.

\- Light and dark modes.

\- Smooth, lightweight animations.

\- Simple and intuitive navigation.

\- Friendly visual identity centered around the customizable companion.

\- Avoid excessive gradients, glow effects, glassmorphism, unnecessary cards, decorative icons, and generic AI-generated design patterns.



Prioritize usability, simplicity, and visual consistency.



\## 8. Security, privacy, and performance



\- Process and store protection data locally.

\- Never collect or transmit browsing history.

\- Never intercept HTTPS content or install root certificates.

\- Use secure upstream DNS resolution.

\- Request only necessary permissions.

\- Minimize battery, RAM, CPU, and network consumption.

\- Handle IPv4, IPv6, DNS failures, encrypted DNS limitations, cached domains, and VPN conflicts.

\- Keep protection operational independently of the React Native UI.

\- Synchronize native protection events, history, and companion settings reliably, including when the JavaScript runtime is inactive.

\- Clearly document technical limitations instead of pretending that DNS filtering can detect every website or browsing session.



\## 9. Implementation and delivery



Before coding, briefly define the architecture, project structure, and required dependencies.



Verify that the selected React Native libraries actually support the required Android functionality. If a necessary capability is unavailable, implement the smallest possible native module and document why it was required.



Then implement the complete application.



Deliver:



\- Complete working source code.

\- Functional DNS filtering and website blocking.

\- Functional customizable system overlay.

\- Permission management and background protection.

\- Local risk history and settings.

\- Complete application screens.

\- Local companion assets.

\- README with installation, testing, and APK build instructions.



Do not use mock functionality, fake statistics, placeholder protection mechanisms, simulated DNS filtering, or non-functional buttons.



Build the application, test its core features, resolve compilation and runtime errors, and report any remaining technical limitations.



Prioritize actual functionality, privacy, reliability, simplicity, and zero operating costs. Do not introduce unnecessary features or dependencies.

