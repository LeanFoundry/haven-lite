package rcbridge

import (
	"slices"
	"testing"

	"github.com/rclone/rclone/fs"
)

// TestOnlySupportedBackendsAreLinked keeps the provider list the app offers
// (Google Drive and SFTP, plus the device's own files for sync) equal to what
// the library carries. `backend/all` would add 30 MB to the APK. rclone's own
// fs/operations links crypt; the app does not offer it.
func TestOnlySupportedBackendsAreLinked(t *testing.T) {
	var got []string
	for _, backend := range fs.Registry {
		got = append(got, backend.Name)
	}
	slices.Sort(got)
	want := []string{"crypt", "drive", "local", "sftp"}
	if !slices.Equal(got, want) {
		t.Fatalf("linked backends = %v, want %v", got, want)
	}
}
