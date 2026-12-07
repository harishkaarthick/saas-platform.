/** @type {import('tailwindcss').Config} */
export default {
  darkMode: 'class',
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {
      colors: {
        background: 'rgb(var(--background) / <alpha-value>)',
        foreground: 'rgb(var(--foreground) / <alpha-value>)',
        'deep-navy': 'rgb(var(--deep-navy) / <alpha-value>)',
        'deep-blue': 'rgb(var(--deep-blue) / <alpha-value>)',
        'ice-blue': 'rgb(var(--ice-blue) / <alpha-value>)',
        mint: 'rgb(var(--mint) / <alpha-value>)',
        surface: 'rgb(var(--surface) / <alpha-value>)',
        card: 'rgb(var(--surface) / <alpha-value>)',
        popover: 'rgb(var(--surface) / <alpha-value>)',
        accent: 'rgb(var(--sky) / <alpha-value>)',
        border: 'rgb(var(--border) / <alpha-value>)',
        muted: 'rgb(var(--muted) / <alpha-value>)',
        ring: 'rgb(var(--primary) / <alpha-value>)',
        primary: {
          50: '#E5F5FF', 100: '#CCEAF9', 200: '#A6D8F1', 300: '#7CC6E9',
          400: '#429DCE', 500: 'rgb(var(--primary) / <alpha-value>)',
          600: '#0D619E', 700: '#07518A', 800: '#0B3E62', 900: '#10243A',
          DEFAULT: 'rgb(var(--primary) / <alpha-value>)'
        },
        slate: {
          50: 'rgb(var(--slate-50) / <alpha-value>)',
          100: 'rgb(var(--slate-100) / <alpha-value>)',
          200: 'rgb(var(--slate-200) / <alpha-value>)',
          300: 'rgb(var(--slate-300) / <alpha-value>)',
          400: 'rgb(var(--slate-400) / <alpha-value>)',
          500: 'rgb(var(--slate-500) / <alpha-value>)',
          600: 'rgb(var(--slate-600) / <alpha-value>)',
          700: 'rgb(var(--slate-700) / <alpha-value>)',
          800: 'rgb(var(--slate-800) / <alpha-value>)',
          900: 'rgb(var(--slate-900) / <alpha-value>)',
          950: 'rgb(var(--slate-950) / <alpha-value>)'
        },
        zinc: {
          800: '#183A59',
          900: '#14314F',
          950: '#10243A'
        },
        sky: {
          400: '#80FFD9',
          500: 'rgb(var(--sky) / <alpha-value>)',
          600: '#00B98F'
        }
      },
      backgroundImage: {
        'brand-gradient': 'var(--brand-gradient)',
        'brand-secondary-gradient': 'var(--brand-secondary-gradient)'
      }
    },
  },
  plugins: [],
}
