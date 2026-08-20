# Export contract

Required assertions:

- final URI exists only after successful validation;
- file size is positive and container opens;
- video track exists and sample timestamps increase monotonically;
- duration matches the project within an explicit tolerance;
- first, middle and last requested regions produce decoded frames;
- width, height, rotation and display aspect ratio match policy;
- audio presence, duration and source/replacement policy match the project;
- seed, filter order and modulation envelope are frozen in the job snapshot;
- cancel stops work cooperatively, deletes partial output and preserves the editable project;
- failure records a stable error category without publishing corrupt media.

Suggested fixtures:

- 2 s color bars at 30 fps, no audio;
- 3 s moving timestamp overlay with a tone;
- portrait source with rotation metadata;
- still image converted to a short video;
- source with unusual dimensions that require encoder alignment;
- one project with a sharp Drop Curve peak at the midpoint.
