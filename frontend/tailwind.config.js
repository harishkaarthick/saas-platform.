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
        surface: 'rgb(var(--surface) / <alpha-value>)',
        card: 'rgb(var(--surface) / <alpha-value>)',
        popover: 'rgb(var(--surface) / <alpha-value>)',
        accent: 'rgb(var(--sky) / <alpha-value>)',
        border: 'rgb(var(--border) / <alpha-value>)',
        muted: 'rgb(var(--muted) / <alpha-value>)',
        ring: 'rgb(var(--primary) / <alpha-value>)',
        primary: {
          50: '#EAF4FB', 100: '#D5E9F7', 200: '#ABD3EF', 300: '#80BDE7',
          400: '#398FCB', 500: 'rgb(var(--primary) / <alpha-value>)',
          600: '#0D5D9F', 700: '#0B4A7F', 800: '#0C3150', 900: '#111439',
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
          800: '#1A1E4B',
          900: '#171B48',
          950: '#111439'
        },
        sky: {
          400: '#68FFD7',
          500: 'rgb(var(--sky) / <alpha-value>)',
          600: '#00D9A1'
        }
      },
      backgroundImage: {
        'brand-gradient': 'var(--brand-gradient)'
      }
    },
  },
  plugins: [],
}
