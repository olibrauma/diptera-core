# This device

- The phone itself, not an emulated product. The screen calls it by the phone's
  model name ("Pixel 8a"). The categories to send are chosen by the user.
- Uses the key names of the Soracom GPS Multiunit. That is the shape this app has always
  sent, and a reader would have no way to read names of our own. It differs in
  four ways:
  - It does not limit the categories to what the device has.
  - It sends the battery as a percentage. The 1 to 3 steps suit that device; with
    nothing to imitate here, there is no reason to drop the detail.
  - It adds the time. `time` is UNIX time in milliseconds; the key name and unit
    match the GPS + Beacon Edge Unit.
  - It does not add a report type. The 0 and 1 of `type` are that device's
    vocabulary, and using them here, where nothing is imitated, would be false.
- `alt`, `speed`, `bearing`, `lux`, `fix_time` and `accuracy` are fields this
  app adds. All but `lux` come with a position fix, so they are not sent when
  location is not sent.
- formats: `binary` is not offered. It copies a device's byte layout, so using
  it with nothing to imitate would send a layout we made up.
