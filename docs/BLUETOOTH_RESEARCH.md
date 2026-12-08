# DS3 Connect — Bluetooth research (Android 11)

## Confirmed from upstream sources

- DsHidMini pairs a wired DualShock 3 by writing the Bluetooth host address into the controller.
- The controller's own Bluetooth address is read with HID Feature report value `0x03F2`.
- The paired host address is read with Feature report value `0x03F5`.
- Pairing writes Feature report `0x03F5` with an 8-byte payload: `01 00` followed by the six host-address bytes.
- The upstream Windows implementation sends these as HID class/interface control transfers. This is the USB-side operation to reproduce, not a generic Bluetooth pairing dialog.

Upstream references:
- https://github.com/nefarius/DsHidMini/blob/master/driver/Ds3.c
- https://github.com/nefarius/DsHidMini/blob/master/driver/Ds3.h
- https://github.com/nefarius/DsHidMini/blob/master/driver/DsUsb.c
- https://github.com/nefarius/BthPS3

## Android Bluetooth feasibility

The DualShock 3 wireless side uses classic Bluetooth HID over L2CAP. BthPS3 is not an Android library: it includes Windows kernel-mode profile and filter drivers and a workaround for reserved L2CAP PSM handling.

Android's public `BluetoothDevice.createL2capChannel(int)` API is for LE Connection-oriented Channels (CoC), not the classic L2CAP HID control/interrupt channels used by the DS3. Therefore this API is not a drop-in replacement for BthPS3.

A normal Android app without root or privileged/system integration cannot be assumed to register the classic DS3 HID L2CAP server endpoints. We must prove a supported Android route before promising wireless operation. Possible research directions are Android's built-in HID host stack/device support and whether the device firmware/vendor Bluetooth stack exposes a compatible route; neither is confirmed for the Redmi 9A / Android 11 yet.

## Staged implementation plan

1. USB read-only diagnostics: request Android USB permission, identify the HID interface, read Feature 0xF2 and 0xF5, and display addresses. Do not write to the controller yet.
2. USB pairing: only after read-only reports are validated on a real controller, add an explicit user-triggered write of Feature 0xF5, then read it back to verify.
3. Bluetooth: prototype the Android-side classic HID/L2CAP path separately. If Android 11 blocks the required reserved PSM server endpoints without system privileges, document that limitation and do not present a fake connected state.

## Important test conditions

- Use a USB data cable and OTG adapter.
- Android must grant USB permission to DS3 Connect.
- A device showing up in the USB list is not proof that HID feature reports are supported.
- A successful write is not proof of wireless connection; only actual incoming Bluetooth input reports prove that.
