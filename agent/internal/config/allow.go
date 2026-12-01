package config

import (
	"fmt"
	"os"
	"regexp"

	toml "github.com/pelletier/go-toml/v2"
)

var hostnamePattern = regexp.MustCompile(`^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$`)

// UpdateAllowedNodes updates the configured node list while retaining other TOML keys.
func UpdateAllowedNodes(path, hostname string, remove bool) (bool, error) {
	if !hostnamePattern.MatchString(hostname) {
		return false, fmt.Errorf("invalid hostname %q: use a lowercase MagicDNS label containing letters, digits, and hyphens", hostname)
	}
	if _, err := Load(path); err != nil {
		return false, err
	}
	data, err := os.ReadFile(path)
	if err != nil {
		return false, err
	}
	var doc map[string]any
	if err := toml.Unmarshal(data, &doc); err != nil {
		return false, err
	}
	var nodes []string
	if raw, ok := doc["allowed_nodes"]; ok {
		values, ok := raw.([]any)
		if !ok {
			return false, fmt.Errorf("allowed_nodes must be an array of strings")
		}
		for _, v := range values {
			s, ok := v.(string)
			if !ok {
				return false, fmt.Errorf("allowed_nodes must be an array of strings")
			}
			nodes = append(nodes, s)
		}
	}
	found := false
	updated := make([]string, 0, len(nodes)+1)
	for _, node := range nodes {
		if node == hostname {
			found = true
			if remove {
				continue
			}
		}
		updated = append(updated, node)
	}
	if !remove && !found {
		updated = append(updated, hostname)
	}
	if found == !remove {
		return false, nil
	}
	doc["allowed_nodes"] = updated
	data, err = toml.Marshal(doc)
	if err != nil {
		return false, err
	}
	if err = os.WriteFile(path, data, 0600); err != nil {
		return false, err
	}
	return true, nil
}
