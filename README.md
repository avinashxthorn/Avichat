# Fieldbook
An independent, offline English study companion for RAJUVAS first-year B.V.Sc. & A.H. students. Not an official RAJUVAS product and not a collection of official previous exam papers.
 
## Run
- Web: serve the `web/` directory from a static HTTP server.
- Android: run `gradle -p android :app:assembleDebug`, using JDK 17, Gradle 8.9 and Android SDK 35, or download the APK artifact from the Android APK workflow.
 
The app does not require an account or send quiz progress to a server. Browser storage is local to your device. Written answers are intended for self-marking using the included model answers and rubrics.
 
Study scope: [RAJUVAS BVSc & AH syllabus](https://rajuvas.ac.in/wp-content/uploads/2021/12/BV.Sc-AH.pdf).

## Authoring references (not bundled as papers)
- [MJF archive: RAJUVAS Anatomy and Physiology](https://elibrary.mjfveterinarycollege.org/question?page=10)
- [RAJUVAS Veterinary Anatomy I, 2023 scan](https://elibrary.mjfveterinarycollege.org/public/images/question/1718777464.VAN%20PAPER%201st%202023.pdf)
- [RAJUVAS LPM II, 2017 scan](https://elibrary.mjfveterinarycollege.org/public/images/question/1637910780.Livestock%20Production%20and%20Management%202nd%202017%20New.pdf)
- [MJF practical manual catalogue](https://elibrary.mjfveterinarycollege.org/manuals)
- [MJF Veterinary Physiology Practical Manual I](https://elibrary.mjfveterinarycollege.org/public/images/manuals/1717587306.VETERINARY%20PHYSIOLOGY%20VOLUME-%201st.pdf)

## 1.1 release
- Rebuilt the mobile navigation, home screen, and practical lab.
- Added real microscope-image stations separately from gross anatomy specimens. Each slide is attributed at point of use and in the offline credits.
- Replaced the original bone renderer with an offline Three.js viewer using the licensed bovine specimen geometry. The code and asset licenses remain separate; see `web/specimens/credits.html` and the bundled third-party notices.
- Packaged as an in-place Android update for the APK distributed in chat. Existing progress is stored locally under the same application ID.
