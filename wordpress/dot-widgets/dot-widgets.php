<?php
/**
 * Plugin Name: Dot Widgets
 * Description: Gives the Dot Widgets phone app three read-only numbers: pending updates, server load and new form entries.
 * Version: 1.0.0
 * Requires at least: 6.0
 * Requires PHP: 7.4
 * License: GPL-2.0-or-later
 */

defined( 'ABSPATH' ) || exit;

add_action( 'rest_api_init', function () {
	register_rest_route( 'dot-widgets/v1', '/status', array(
		'methods'             => 'GET',
		'callback'            => 'dot_widgets_status',
		'permission_callback' => function () {
			return current_user_can( 'manage_options' );
		},
	) );
} );

function dot_widgets_status() {
	$leads    = dot_widgets_leads();
	$response = rest_ensure_response( array(
		'updates'     => dot_widgets_updates(),
		'load'        => dot_widgets_load(),
		'leads_week'  => $leads ? $leads['week'] : null,
		'leads_today' => $leads ? $leads['today'] : 0,
	) );
	$response->header( 'Cache-Control', 'no-store, private' );
	return $response;
}

/** Reads what WordPress already found on its own schedule, so a request never triggers a slow check. */
function dot_widgets_updates() {
	$count = 0;
	foreach ( array( 'update_plugins', 'update_themes' ) as $name ) {
		$found = get_site_transient( $name );
		$count += isset( $found->response ) ? count( (array) $found->response ) : 0;
	}
	$core = get_site_transient( 'update_core' );
	if ( ! empty( $core->updates[0]->response ) && 'upgrade' === $core->updates[0]->response ) {
		++$count;
	}
	return $count;
}

/** One-minute load as a percentage of all processor cores, or null when the host does not share it. */
function dot_widgets_load() {
	$load = function_exists( 'sys_getloadavg' ) ? sys_getloadavg() : false;
	if ( ! is_array( $load ) ) {
		return null;
	}
	$info  = @is_readable( '/proc/cpuinfo' ) ? (string) @file_get_contents( '/proc/cpuinfo' ) : ''; // phpcs:ignore
	$cores = preg_match_all( '/^processor\s*:/m', $info );
	return $cores ? (int) round( min( 999, $load[0] / $cores * 100 ) ) : null;
}

/** Entries from the form plugins found on this site, or null when there are none. */
function dot_widgets_leads() {
	global $wpdb;
	// table => array( date column, extra condition, whether dates are stored in UTC )
	$tables = array(
		'bricks_form_submissions' => array( 'created_at', '', false ),
		'fluentform_submissions'  => array( 'created_at', "status <> 'trashed'", false ),
		'gf_entry'                => array( 'date_created', "status = 'active'", true ),
		'wpforms_entries'         => array( 'date', '', true ),
		'e_submissions'           => array( 'created_at_gmt', "status <> 'trash'", true ),
	);
	$now   = time();
	$today = ( new DateTimeImmutable( 'today', wp_timezone() ) )->getTimestamp();
	$sum   = array( 'week' => 0, 'today' => 0 );
	$found = false;

	$hide = $wpdb->suppress_errors();
	foreach ( $tables as $name => $rule ) {
		$table = $wpdb->prefix . $name;
		if ( $wpdb->get_var( $wpdb->prepare( 'SHOW TABLES LIKE %s', $wpdb->esc_like( $table ) ) ) !== $table ) {
			continue;
		}
		list( $column, $extra, $utc ) = $rule;
		$date = function ( $time ) use ( $utc ) {
			return $utc ? gmdate( 'Y-m-d H:i:s', $time ) : wp_date( 'Y-m-d H:i:s', $time );
		};
		// Table, column and condition come only from the list above.
		$row = $wpdb->get_row( $wpdb->prepare(
			"SELECT COUNT(*) AS week, SUM(`$column` >= %s) AS today FROM `$table` WHERE `$column` >= %s" . ( $extra ? " AND $extra" : '' ), // phpcs:ignore
			$date( $today ),
			$date( $now - 7 * DAY_IN_SECONDS )
		) );
		if ( $row ) {
			$found         = true;
			$sum['week']  += (int) $row->week;
			$sum['today'] += (int) $row->today;
		}
	}
	$wpdb->suppress_errors( $hide );

	if ( post_type_exists( 'flamingo_inbound' ) ) { // Contact Form 7 with Flamingo.
		$found = true;
		foreach ( array( 'week' => $now - 7 * DAY_IN_SECONDS, 'today' => $today ) as $key => $from ) {
			$query       = new WP_Query( array( 'post_type' => 'flamingo_inbound', 'post_status' => 'publish', 'posts_per_page' => 1, 'fields' => 'ids', 'date_query' => array( array( 'column' => 'post_date_gmt', 'after' => gmdate( 'Y-m-d H:i:s', $from ), 'inclusive' => true ) ) ) );
			$sum[ $key ] += (int) $query->found_posts;
		}
	}
	return $found ? $sum : null;
}
