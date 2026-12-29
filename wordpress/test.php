<?php
// Runs the plugin against small stand-ins for WordPress: php wordpress/test.php
define( 'ABSPATH', '/' ); define( 'DAY_IN_SECONDS', 86400 );
$GLOBALS['t'] = array(); $GLOBALS['types'] = array(); $GLOBALS['can'] = false;
class Resp { public $d; public $h = array(); function __construct( $d ) { $this->d = $d; } function header( $k, $v ) { $this->h[ $k ] = $v; } }
class WP_Query { public $found_posts; function __construct( $a ) { $this->found_posts = strtotime( $a['date_query'][0]['after'] . ' UTC' ) < time() - 2 * 86400 ? 4 : 1; } }
class DB { public $prefix = 'wp_'; public $have = array(); public $sql = array();
	function suppress_errors( $x = true ) { return false; } function esc_like( $s ) { return addcslashes( $s, '_%\\' ); }
	function prepare( $q, ...$a ) { foreach ( $a as $x ) { $q = preg_replace( '/%s/', "'" . addslashes( $x ) . "'", $q, 1 ); } return $q; }
	function get_var( $q ) { preg_match( "/'(.*)'/", stripslashes( stripslashes( $q ) ), $m ); return in_array( $m[1], $this->have, true ) ? $m[1] : null; }
	function get_row( $q ) { $this->sql[] = $q; return (object) array( 'week' => '5', 'today' => '2' ); } }
$wpdb = new DB();
function add_action( $h, $f ) { $f(); } function register_rest_route( $n, $r, $a ) { $GLOBALS['route'] = array( "$n$r", $a ); }
function current_user_can( $c ) { return $GLOBALS['can'] && 'manage_options' === $c; } function rest_ensure_response( $d ) { return new Resp( $d ); }
function get_site_transient( $n ) { return $GLOBALS['t'][ $n ] ?? false; } function post_type_exists( $n ) { return in_array( $n, $GLOBALS['types'], true ); }
function wp_timezone() { return new DateTimeZone( 'Asia/Kolkata' ); } function wp_date( $f, $t ) { return ( new DateTime( "@$t" ) )->setTimezone( wp_timezone() )->format( $f ); }
require __DIR__ . '/dot-widgets/dot-widgets.php';
$n = 0; function same( $a, $b, $m ) { global $n; if ( $a !== $b ) { echo "FAIL $m: "; var_dump( $a ); exit( 1 ); } ++$n; }
same( $route[0], 'dot-widgets/v1/status', 'route' ); same( $route[1]['permission_callback'](), false, 'visitors are refused' ); $can = true; same( $route[1]['permission_callback'](), true, 'admins may read' );
$r = dot_widgets_status(); same( $r->d['updates'], 0, 'no updates' ); same( $r->d['leads_week'], null, 'no form plugin' ); same( $r->h['Cache-Control'], 'no-store, private', 'not cached' ); same( is_int( $r->d['load'] ), true, 'load' );
$t = array( 'update_plugins' => (object) array( 'response' => array( 1, 2, 3 ) ), 'update_themes' => (object) array( 'response' => array( 1 ) ), 'update_core' => (object) array( 'updates' => array( (object) array( 'response' => 'upgrade' ) ) ) );
same( dot_widgets_updates(), 5, 'updates' ); $t['update_core']->updates[0]->response = 'latest'; same( dot_widgets_updates(), 4, 'core is current' );
$wpdb->have = array( 'wp_gf_entry', 'wp_bricks_form_submissions' ); same( dot_widgets_leads(), array( 'week' => 10, 'today' => 4 ), 'two form plugins' );
same( strpos( $wpdb->sql[1], "status = 'active'" ) > 0, true, 'gravity condition' ); $types = array( 'flamingo_inbound' ); $wpdb->have = array(); same( dot_widgets_leads(), array( 'week' => 4, 'today' => 1 ), 'flamingo' );
echo "$n plugin checks passed\n";
