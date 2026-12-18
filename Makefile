# drsconnect — build and install helpers (user-level: no sudo needed except for the optional camera module).
PREFIX ?= $(HOME)/.local
BINDIR ?= $(PREFIX)/bin
UNITDIR ?= $(HOME)/.config/systemd/user

.PHONY: all agent android test install uninstall install-camera-module help

help:
	@echo "make agent      build the Go agent into ./bin/drsconnectd"
	@echo "make android    build the debug APK (needs the Android SDK)"
	@echo "make test       run Go, Android and scripts tests"
	@echo "make install    install agent + scripts + systemd user unit, enable and start it"
	@echo "make uninstall  stop and remove them (config in ~/.config/drsconnect is kept)"
	@echo "make install-camera-module   print the sudo commands for the virtual camera"

all: agent

agent:
	cd agent && go build -o ../bin/drsconnectd ./cmd/drsconnectd

android:
	cd android && ./gradlew assembleDebug

test:
	cd agent && go vet ./... && go test ./... -race -count=1
	cd scripts && python3 -m unittest discover -s drsconnect_files/tests -t .
	cd android && ./gradlew testDebugUnitTest

install: agent
	install -d $(BINDIR) $(UNITDIR)
	install -m 0755 bin/drsconnectd $(BINDIR)/drsconnectd
	install -m 0755 scripts/drsconnect-cam $(BINDIR)/drsconnect-cam
	install -m 0755 scripts/drsconnect-adb $(BINDIR)/drsconnect-adb
	install -m 0755 scripts/drsconnect-files $(BINDIR)/drsconnect-files $(BINDIR)/drsconnect-adb
	cp -r scripts/drsconnect_files $(BINDIR)/
	install -m 0644 packaging/systemd/drsconnectd.service $(UNITDIR)/drsconnectd.service
	systemctl --user daemon-reload
	@echo
	@echo "Installed. Next: allow your phone, then start the service and pair:"
	@echo "  drsconnectd allow <phone-hostname-in-tailscale>"
	@echo "  systemctl --user enable --now drsconnectd"
	@echo "  drsconnectd pair"

uninstall:
	-systemctl --user disable --now drsconnectd
	rm -f $(UNITDIR)/drsconnectd.service $(BINDIR)/drsconnectd $(BINDIR)/drsconnect-cam $(BINDIR)/drsconnect-files $(BINDIR)/drsconnect-adb
	rm -rf $(BINDIR)/drsconnect_files
	systemctl --user daemon-reload

install-camera-module:
	@echo "Run these as root to load the virtual camera now and on every boot:"
	@echo "  sudo apt install v4l2loopback-dkms v4l-utils linux-headers-\$$(uname -r)"
	@echo "  sudo install -m 0644 packaging/modprobe/v4l2loopback.conf /etc/modprobe.d/drsconnect-v4l2loopback.conf"
	@echo "  sudo install -m 0644 packaging/modprobe/modules-load.conf /etc/modules-load.d/drsconnect-v4l2loopback.conf"
	@echo "  sudo modprobe v4l2loopback devices=1 exclusive_caps=1 card_label=drsconnect-camera video_nr=10"
