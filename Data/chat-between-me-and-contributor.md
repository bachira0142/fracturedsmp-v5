6:14 PM
]
Vsad [CODE], 
:
@Founder | Bachira Executable what u did in the release v1.0.2
[
6:15 PM
]
Founder | Bachira Executable
:
gui update and error fix
[
6:15 PM
]
Founder | Bachira Executable
:
custom gui instead of normal inventory
[
6:15 PM
]
Founder | Bachira Executable
:
just checking it
[
6:15 PM
]
Vsad [CODE], 
:
bro
[
6:15 PM
]
Vsad [CODE], 
:
dont check on main repo dude, its interfearing with my work and pipeline
[
6:16 PM
]
Vsad [CODE], 
:
you can fork the plugin, and test it on another server
[
6:16 PM
]
Founder | Bachira Executable
:
ye ye not it our serverer
[
6:16 PM
]
Vsad [CODE], 
:
may u repos too 🙂
[
6:16 PM
]
Vsad [CODE], 
:
publish only work according to our next release goals i defined in ⁠📣・staff-announcements
[
6:19 PM
]
Founder | Bachira Executable
:
ye ye
[
6:19 PM
]
Vsad [CODE], 
:
great
[
6:19 PM
]
Vsad [CODE], 
:
give me the list of what small fixes u be working on
[
6:20 PM
]
Founder | Bachira Executable
:
sure
[
6:20 PM
]
Vsad [CODE], 
:
yo
[
6:21 PM
]
Vsad [CODE], 
:
there is an ROADMAP.md you can read in repo to see what we are doing, in my local setup, im about to start phase 6: UI polish and UX
[
6:21 PM
]
Vsad [CODE], 
:
here is my list of what im going to do
6:22 PM
]
Vsad [CODE], 
:
@Founder | Bachira Executable talk here abut developent stuff
[
6:22 PM
]
Vsad [CODE], 
:
im doing this
[
6:22 PM
]
Vsad [CODE], 
:
Phase 5: Comprehensive Test Matrix (initiated, continuing)

    Focus: Integration tests for full command flows
    What's needed: /balance → /pay → /baltop flows; /ah sell → /ah collect; /shop buy/sell; /kit, /home, /warp, /role commands; /freeze, /lagreport flows; GitHub Actions CI matrix
    Status: 5 test classes created (23 methods) — can be expanded
    Assign to: QA/Testing specialist

Phase 6: Polish & UX (starting)

    Focus: GUI updates and custom inventory design
    What's needed: Custom GUI instead of normal inventory, error fixes, UX polish across all modules (contributor v1.0.2 already has GUI work)
    Status: GUI updates in progress; builds on contributor's v1.0.2 work
    Assign to: UI/Design specialist

    Phase 7: Documentation & Release (planning)

    Focus: README, CHANGELOG, PERFORMANCE, DECISIONS docs; versioned releases
    What's needed: Write documentation for completed features; create release notes; version the jar
    Status: pending; roadmap item for later release after core features
    Assign to: Documentation specialist

    Phase 4: Public API JAR (resuming from deferred)

    Focus: Public API JAR generation; expose module interfaces
    What's needed: Generate shaded JAR with proper packaging; document API surfaces; versioning
    Status: deferred to later release; can be worked on after core features stabilize
    Assign to: Build/Release engineer

Priority Order: 5 → 6 → 7 → 4 
[
6:23 PM
]
Founder | Bachira Executable
:
what i am into 
v2.0.0-alpha.1 (Core & Infrastructure): build.gradle.kts (Citizens, HikariCP MySQL, apiJar, contents: write CI fix), api/, compat/ shims, MSPT guardrails, and glowing GUI controls.

v2.0.0-alpha.2 (Gameplay & Social): Redesigned Roles, Teams, Enhanced Name Highlighting, Polished Scoreboard, AFK Area + Shards, and upgraded Shop/Orders/AH.

v2.0.0 (Interactive & Polish): Citizens NPC traits, Hoverboard + Leaderboards, Animations/Particles, Real-time Staff Control Panel, full JUnit 5 test matrix, and updated docs/.
[
6:23 PM
]
Vsad [CODE], 
:
bet
[
6:23 PM
]
Founder | Bachira Executable
:
i jumped to v2
[
6:24 PM
]
Vsad [CODE], 
:
version 2!!??
[
6:24 PM
]
Vsad [CODE], 
:
bro
[
6:24 PM
]
Founder | Bachira Executable
:
nah jk
[
6:24 PM
]
Vsad [CODE], 
:
thank god
[
6:24 PM
]
Vsad [CODE], 
:
also
[
6:24 PM
]
Founder | Bachira Executable
:
its my v2 not ser v2
[
6:24 PM
]
Founder | Bachira Executable
:
server v2 will take time
[
6:24 PM
]
Vsad [CODE], 
:
code it good and dont mess up things and watch up for what i post in new releases and ill watch up urs
[
6:25 PM
]
Founder | Bachira Executable
:
i will create a  seperate repo and i will give perms to you to access mine because its confusing when me and you uplkoad everything same
[
6:26 PM
]
Vsad [CODE], 
:
but how we will manage to get ur repo code into mine and then create an final plugin with github actions?
[
6:27 PM
]
Founder | Bachira Executable
:
idk
[
6:27 PM
]
Founder | Bachira Executable
:
lol
[
6:27 PM
]
Founder | Bachira Executable
:
you have to figure it out
[
6:27 PM
]
Vsad [CODE], 
:
yeah thats the problem
[
6:27 PM
]
Vsad [CODE], 
:
bro just make pull requests of ur changes after u verified and tesed ur plugin in another test server and ill accept it into my main branch and if something is wrong, i can figure out
[
6:27 PM
]
Vsad [CODE], 
:
🙂
[
6:28 PM
]
Vsad [CODE], 
:
🙁
[
6:28 PM
]
Vsad [CODE], 
:
'_'
[
6:28 PM
]
Vsad [CODE], 
:
I'll begin implementing v2.0.0-alpha.2 gameplay & social features. Let me start by enhancing the existing Roles system and adding Teams functionality.
[
6:28 PM
]
Founder | Bachira Executable
:
ok nice
[
6:28 PM
]
Vsad [CODE], 
:
aight'